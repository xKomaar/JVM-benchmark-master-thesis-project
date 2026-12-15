#!/usr/bin/env python3
from __future__ import annotations

import argparse
import csv
import html
import json
import math
import statistics
from collections import defaultdict
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any


VARIANT_ORDER = [
    "servlet-platform-jvm",
    "servlet-virtual-jvm",
    "reactive-jvm",
    "servlet-platform-native",
    "servlet-virtual-native",
    "reactive-native",
    "jmh-jvm",
]

VARIANT_COLORS = {
    "servlet-platform-jvm": "#2563eb",
    "servlet-virtual-jvm": "#16a34a",
    "reactive-jvm": "#f59e0b",
    "servlet-platform-native": "#60a5fa",
    "servlet-virtual-native": "#4ade80",
    "reactive-native": "#fbbf24",
    "jmh-jvm": "#8b5cf6",
}

SCENARIO_LABELS = {
    "scenario-01-startup": "Zimny start",
    "scenario-02-db-io": "BD we/wy",
    "scenario-03-http-fanout": "Komunikacja HTTP",
    "scenario-04-cpu-bound": "Scenariusz procesorowy",
    "scenario-04-cpu-jmh": "Mikrobenchmark procesorowy JMH",
    "scenario-05-memory-bound": "Scenariusz pamięciowy",
    "scenario-06-mixed-workload": "Scenariusz mieszany",
    "scenario-07-virtual-thread-pinning": "Przypinanie wątków wirtualnych",
}

CAMPAIGN_LABELS = {
    "baseline": "kampania bazowa",
    "stress": "kampania wysokiego obciążenia",
    "steady-state": "kampania pracy długotrwałej",
    "db-thread-scarcity": "kontrola ograniczonej liczby wątków obsługi",
    "db-thread-scaling": "kontrola skalowania liczby wątków obsługi",
    "db-pool-scaling": "kontrola skalowania puli połączeń BD",
    "http-scaling": "kontrola skalowania komunikacji HTTP",
    "memory-control": "kontrola scenariusza pamięciowego",
    "cpu-control": "kontrola scenariusza procesorowego",
    "startup-control": "kontrola zimnego startu",
}

CAMPAIGN_NAMES = {
    "baseline": "bazowa",
    "stress": "wysokiego obciążenia",
    "steady-state": "pracy długotrwałej",
    "db-thread-scarcity": "kontrolna ograniczonej liczby wątków obsługi",
    "db-thread-scaling": "kontrolna skalowania liczby wątków obsługi",
    "db-pool-scaling": "kontrolna skalowania puli połączeń BD",
    "http-scaling": "kontrolna skalowania komunikacji HTTP",
    "memory-control": "kontrolna scenariusza pamięciowego",
    "cpu-control": "kontrolna scenariusza procesorowego",
    "startup-control": "kontrolna zimnego startu",
}

SCENARIO_NUMBERS = {
    "scenario-01-startup": "01",
    "scenario-02-db-io": "02",
    "scenario-03-http-fanout": "03",
    "scenario-04-cpu-bound": "04",
    "scenario-04-cpu-jmh": "04",
    "scenario-05-memory-bound": "05",
    "scenario-06-mixed-workload": "06",
    "scenario-07-virtual-thread-pinning": "07",
}

NUMERIC_FIELDS = [
    "ready_ms",
    "first_req_ms",
    "first_req_latency_ms",
    "startup_rss_mb",
    "req_s",
    "http_reqs",
    "latency_avg_ms",
    "latency_p95_ms",
    "fail_rate_pct",
    "checks_pass_pct",
    "rss_avg_mb",
    "rss_p95_mb",
    "rss_samples",
    "cpu_avg_pct",
    "cpu_p95_pct",
]


@dataclass(frozen=True)
class ChartSpec:
    name: str
    title: str
    subtitle: str
    campaign_kind: str
    scenario: str
    metric: str
    unit: str
    lower_is_better: bool = False


@dataclass(frozen=True)
class FigureEntry:
    title: str
    subtitle: str
    path: Path


def scenario_descriptor(scenario: str) -> str:
    label = SCENARIO_LABELS.get(scenario, scenario)
    if label and not label.startswith(("BD", "RSS", "JMH")):
        label = label[0].lower() + label[1:]
    number = SCENARIO_NUMBERS.get(scenario)
    if number is None:
        return f"scenariusz {label}"
    return f"scenariusz {number} - {label}"


def chart_subtitle(campaign_kind: str, scenario: str, aggregation: str) -> str:
    campaign = CAMPAIGN_NAMES.get(campaign_kind, campaign_kind)
    return f"Kampania {campaign}; {scenario_descriptor(scenario)}; {aggregation} z powtórzeń"


CHARTS = [
    ChartSpec(
        name="startup-ready",
        title="Zimny start: czas gotowości",
        subtitle=chart_subtitle("baseline", "scenario-01-startup", "mediana"),
        campaign_kind="baseline",
        scenario="scenario-01-startup",
        metric="ready_ms_median",
        unit="ms",
        lower_is_better=True,
    ),
    ChartSpec(
        name="startup-rss",
        title="Zimny start: RSS po pierwszym żądaniu",
        subtitle=chart_subtitle("baseline", "scenario-01-startup", "mediana"),
        campaign_kind="baseline",
        scenario="scenario-01-startup",
        metric="startup_rss_mb_median",
        unit="MB",
        lower_is_better=True,
    ),
    ChartSpec(
        name="db-baseline-throughput",
        title="BD we/wy w kampanii bazowej: przepustowość",
        subtitle=chart_subtitle("baseline", "scenario-02-db-io", "średnia"),
        campaign_kind="baseline",
        scenario="scenario-02-db-io",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="db-thread-scarcity-throughput",
        title="BD we/wy: przepustowość przy ograniczonej liczbie wątków obsługi",
        subtitle=chart_subtitle("db-thread-scarcity", "scenario-02-db-io", "średnia"),
        campaign_kind="db-thread-scarcity",
        scenario="scenario-02-db-io",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="db-thread-scarcity-p95",
        title="BD we/wy: p95 opóźnień przy ograniczonej liczbie wątków obsługi",
        subtitle=chart_subtitle("db-thread-scarcity", "scenario-02-db-io", "średnia"),
        campaign_kind="db-thread-scarcity",
        scenario="scenario-02-db-io",
        metric="latency_p95_ms_avg",
        unit="ms",
        lower_is_better=True,
    ),
    ChartSpec(
        name="http-baseline-throughput",
        title="Komunikacja HTTP w kampanii bazowej: przepustowość",
        subtitle=chart_subtitle("baseline", "scenario-03-http-fanout", "średnia"),
        campaign_kind="baseline",
        scenario="scenario-03-http-fanout",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="http-fanout-stress-throughput",
        title="Komunikacja HTTP pod wysokim obciążeniem: przepustowość",
        subtitle=chart_subtitle("stress", "scenario-03-http-fanout", "średnia"),
        campaign_kind="stress",
        scenario="scenario-03-http-fanout",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="http-fanout-stress-p95",
        title="Komunikacja HTTP pod wysokim obciążeniem: p95 opóźnień",
        subtitle=chart_subtitle("stress", "scenario-03-http-fanout", "średnia"),
        campaign_kind="stress",
        scenario="scenario-03-http-fanout",
        metric="latency_p95_ms_avg",
        unit="ms",
        lower_is_better=True,
    ),
    ChartSpec(
        name="cpu-baseline-throughput",
        title="Scenariusz procesorowy w kampanii bazowej: przepustowość",
        subtitle=chart_subtitle("baseline", "scenario-04-cpu-bound", "średnia"),
        campaign_kind="baseline",
        scenario="scenario-04-cpu-bound",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="cpu-control-throughput",
        title="Kontrola scenariusza procesorowego: przepustowość",
        subtitle=chart_subtitle("cpu-control", "scenario-04-cpu-bound", "średnia"),
        campaign_kind="cpu-control",
        scenario="scenario-04-cpu-bound",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="memory-bound-throughput",
        title="Scenariusz pamięciowy w kampanii bazowej: przepustowość",
        subtitle=chart_subtitle("baseline", "scenario-05-memory-bound", "średnia"),
        campaign_kind="baseline",
        scenario="scenario-05-memory-bound",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="memory-bound-rss",
        title="Scenariusz pamięciowy w kampanii bazowej: RSS",
        subtitle=chart_subtitle("baseline", "scenario-05-memory-bound", "średnia"),
        campaign_kind="baseline",
        scenario="scenario-05-memory-bound",
        metric="rss_avg_mb_avg",
        unit="MB",
        lower_is_better=True,
    ),
    ChartSpec(
        name="mixed-baseline-throughput",
        title="Scenariusz mieszany w kampanii bazowej: przepustowość",
        subtitle=chart_subtitle("baseline", "scenario-06-mixed-workload", "średnia"),
        campaign_kind="baseline",
        scenario="scenario-06-mixed-workload",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="mixed-stress-throughput",
        title="Scenariusz mieszany pod wysokim obciążeniem: przepustowość",
        subtitle=chart_subtitle("stress", "scenario-06-mixed-workload", "średnia"),
        campaign_kind="stress",
        scenario="scenario-06-mixed-workload",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="steady-state-http-throughput",
        title="Komunikacja HTTP w kampanii pracy długotrwałej: przepustowość",
        subtitle=chart_subtitle("steady-state", "scenario-03-http-fanout", "średnia"),
        campaign_kind="steady-state",
        scenario="scenario-03-http-fanout",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="steady-state-http-p95",
        title="Komunikacja HTTP w kampanii pracy długotrwałej: p95 opóźnień",
        subtitle=chart_subtitle("steady-state", "scenario-03-http-fanout", "średnia"),
        campaign_kind="steady-state",
        scenario="scenario-03-http-fanout",
        metric="latency_p95_ms_avg",
        unit="ms",
        lower_is_better=True,
    ),
    ChartSpec(
        name="steady-state-cpu-throughput",
        title="Scenariusz procesorowy w kampanii pracy długotrwałej: przepustowość",
        subtitle=chart_subtitle("steady-state", "scenario-04-cpu-bound", "średnia"),
        campaign_kind="steady-state",
        scenario="scenario-04-cpu-bound",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="steady-state-memory-throughput",
        title="Scenariusz pamięciowy w kampanii pracy długotrwałej: przepustowość",
        subtitle=chart_subtitle("steady-state", "scenario-05-memory-bound", "średnia"),
        campaign_kind="steady-state",
        scenario="scenario-05-memory-bound",
        metric="req_s_avg",
        unit="żąd./s",
    ),
    ChartSpec(
        name="steady-state-memory-rss",
        title="Scenariusz pamięciowy w kampanii pracy długotrwałej: RSS",
        subtitle=chart_subtitle("steady-state", "scenario-05-memory-bound", "średnia"),
        campaign_kind="steady-state",
        scenario="scenario-05-memory-bound",
        metric="rss_avg_mb_avg",
        unit="MB",
        lower_is_better=True,
    ),
]


CANONICAL_TABLES = [
    ("startup-summary", "baseline", "scenario-01-startup"),
    ("db-baseline", "baseline", "scenario-02-db-io"),
    ("db-thread-scarcity", "db-thread-scarcity", "scenario-02-db-io"),
    ("http-fanout-baseline", "baseline", "scenario-03-http-fanout"),
    ("http-fanout-stress", "stress", "scenario-03-http-fanout"),
    ("cpu-baseline", "baseline", "scenario-04-cpu-bound"),
    ("cpu-control", "cpu-control", "scenario-04-cpu-bound"),
    ("memory-bound", "baseline", "scenario-05-memory-bound"),
    ("mixed-baseline", "baseline", "scenario-06-mixed-workload"),
    ("mixed-stress", "stress", "scenario-06-mixed-workload"),
]

CONTROL_MATRIX_TABLES = [
    ("startup-control", "startup-control"),
    ("db-thread-scaling", "db-thread-scaling"),
    ("db-pool-scaling", "db-pool-scaling"),
    ("http-scaling", "http-scaling"),
    ("memory-control", "memory-control"),
    ("steady-state", "steady-state"),
]

CONTROL_MATRIX_KINDS = {campaign_kind for _, campaign_kind in CONTROL_MATRIX_TABLES}


def main() -> int:
    args = parse_args()
    results_dir = args.results_dir.resolve()
    if not results_dir.exists():
        raise SystemExit(f"Results directory does not exist: {results_dir}")

    out_dir = (args.out or Path("reports") / f"{results_dir.name}-report").resolve()
    tables_dir = out_dir / "tables"
    figures_dir = out_dir / "figures"
    tables_dir.mkdir(parents=True, exist_ok=True)
    figures_dir.mkdir(parents=True, exist_ok=True)

    rows = discover_runs(results_dir)
    if not rows:
        raise SystemExit(f"No run-metadata.json files found under: {results_dir}")

    measured_rows = [row for row in rows if not row["calibration"]]
    summary = aggregate(rows, include_campaign=True)
    canonical_rows = [row for row in measured_rows if row["campaign_kind"] not in CONTROL_MATRIX_KINDS]
    canonical_summary = aggregate(canonical_rows, include_campaign=False)
    quality = build_quality_checks(rows, summary)
    ratios = build_ratio_rows(canonical_summary)
    thesis_rows = build_thesis_rows(canonical_summary, ratios)
    campaign_config = build_campaign_config_rows(rows)
    baseline_stress = build_baseline_stress_rows(canonical_summary)
    jmh_rows = discover_jmh_rows(results_dir)
    jmh_summary = build_jmh_summary_rows(jmh_rows)
    pinning_rows = discover_pinning_rows(results_dir)
    pinning_summary = build_pinning_summary_rows(pinning_rows)

    write_csv(tables_dir / "runs.csv", rows)
    write_csv(tables_dir / "summary-by-campaign.csv", summary)
    write_csv(tables_dir / "summary.csv", canonical_summary)
    write_csv(tables_dir / "quality-checks.csv", quality)
    write_csv(tables_dir / "ratios.csv", ratios)
    write_csv(tables_dir / "thesis-summary.csv", thesis_rows)
    write_csv(tables_dir / "campaign-config.csv", campaign_config)
    write_csv(tables_dir / "baseline-vs-stress.csv", baseline_stress)
    write_csv(tables_dir / "jmh-results.csv", jmh_rows)
    write_csv(tables_dir / "jmh-summary.csv", jmh_summary)
    write_csv(tables_dir / "pinning-results.csv", pinning_rows)
    write_csv(tables_dir / "pinning-summary.csv", pinning_summary)

    canonical_tables = {}
    for table_name, campaign_kind, scenario in CANONICAL_TABLES:
        table_rows = select_summary(canonical_summary, campaign_kind, scenario)
        canonical_tables[table_name] = table_rows
        write_csv(tables_dir / f"{table_name}.csv", table_rows)

    for table_name, campaign_kind in CONTROL_MATRIX_TABLES:
        table_rows = build_control_matrix_rows(summary, campaign_config, campaign_kind)
        canonical_tables[table_name] = table_rows
        write_csv(tables_dir / f"{table_name}.csv", table_rows)

    recommended_material = build_recommended_material_rows(pinning_summary)
    steady_state_ratios = build_steady_state_ratio_rows(canonical_tables.get("steady-state", []))
    mechanism_notes = build_mechanism_notes(canonical_tables)
    quality_notes = build_quality_notes(quality)
    recommended_figures = build_recommended_figure_rows()
    scenario_interpretation = build_scenario_interpretation_rows(canonical_tables, ratios, baseline_stress)
    hypothesis_verification = build_hypothesis_verification_rows(canonical_tables, ratios)
    chapter_map = build_chapter_map_rows()
    tradeoff_summary = build_tradeoff_summary_rows(canonical_tables)
    long_run_comparison = build_long_run_comparison_rows(canonical_tables)
    safe_claims = build_safe_claim_rows(canonical_tables, ratios, steady_state_ratios)
    limitations = build_limitations_rows(quality_notes)
    draft_paragraphs = build_draft_paragraph_rows(canonical_tables, ratios, steady_state_ratios)

    write_csv(tables_dir / "recommended-thesis-material.csv", recommended_material)
    write_csv(tables_dir / "steady-state-ratios.csv", steady_state_ratios)
    write_csv(tables_dir / "mechanism-notes.csv", mechanism_notes)
    write_csv(tables_dir / "quality-notes.csv", quality_notes)
    write_csv(tables_dir / "recommended-figures.csv", recommended_figures)
    write_csv(tables_dir / "scenario-interpretation.csv", scenario_interpretation)
    write_csv(tables_dir / "hypothesis-verification.csv", hypothesis_verification)
    write_csv(tables_dir / "chapter-map.csv", chapter_map)
    write_csv(tables_dir / "tradeoff-summary.csv", tradeoff_summary)
    write_csv(tables_dir / "long-run-comparison.csv", long_run_comparison)
    write_csv(tables_dir / "safe-claims.csv", safe_claims)
    write_csv(tables_dir / "limitations.csv", limitations)
    write_csv(tables_dir / "draft-paragraphs.csv", draft_paragraphs)

    chart_files: list[FigureEntry] = []
    for spec in CHARTS:
        chart_summary = summary if spec.campaign_kind in CONTROL_MATRIX_KINDS else canonical_summary
        chart_rows = select_summary(chart_summary, spec.campaign_kind, spec.scenario)
        if not chart_rows:
            continue
        chart_path = figures_dir / f"{spec.name}.svg"
        write_bar_chart(chart_path, spec, chart_rows)
        chart_files.append(FigureEntry(spec.title, spec.subtitle, chart_path))

        repeat_rows = select_run_rows(measured_rows, spec.campaign_kind, spec.scenario)
        repeat_metric = raw_metric_name(spec.metric)
        if repeat_rows and repeat_metric is not None:
            repeat_path = figures_dir / f"{spec.name}-repeats.svg"
            write_repeat_chart(repeat_path, spec, repeat_rows, repeat_metric)
            chart_files.append(FigureEntry(f"{spec.title}: rozrzut powtórzeń", chart_subtitle(spec.campaign_kind, spec.scenario, "średnia i rozrzut"), repeat_path))

    for path_name, rows_key, x_column, title, subtitle, x_label in [
        (
            "db-thread-scaling-throughput",
            "db-thread-scaling",
            "platform_tomcat_threads",
            "BD we/wy: wpływ liczby wątków obsługi na przepustowość",
            chart_subtitle("db-thread-scaling", "scenario-02-db-io", "średnia"),
            "liczba wątków obsługi Tomcata",
        ),
        (
            "http-scaling-throughput",
            "http-scaling",
            "vus",
            "Komunikacja HTTP: wpływ liczby użytkowników wirtualnych na przepustowość",
            chart_subtitle("http-scaling", "scenario-03-http-fanout", "średnia"),
            "liczba użytkowników wirtualnych",
        ),
    ]:
        line_rows = canonical_tables.get(rows_key, [])
        if not line_rows:
            continue
        line_path = figures_dir / f"{path_name}.svg"
        write_line_chart(line_path, title, subtitle, line_rows, x_column, x_label, "przepustowość [żąd./s]")
        chart_files.append(FigureEntry(title, subtitle, line_path))

    for ratio_group, file_stem, title, subtitle in ratio_chart_groups():
        ratio_rows = [row for row in ratios if ratio_group(row)]
        if not ratio_rows:
            continue
        ratio_path = figures_dir / f"{file_stem}.svg"
        write_ratio_chart(ratio_path, title, subtitle, ratio_rows)
        chart_files.append(FigureEntry(title, subtitle, ratio_path))

    for campaign_kind, scenario in [
        ("db-thread-scarcity", "scenario-02-db-io"),
        ("stress", "scenario-03-http-fanout"),
        ("baseline", "scenario-05-memory-bound"),
        ("stress", "scenario-06-mixed-workload"),
    ]:
        scatter_rows = select_summary(canonical_summary, campaign_kind, scenario)
        scatter_rows = [
            row for row in scatter_rows
            if row.get("req_s_avg") is not None and row.get("rss_avg_mb_avg") is not None
        ]
        if not scatter_rows:
            continue
        scatter_path = figures_dir / f"scatter-{campaign_kind}-{scenario}.svg"
        write_scatter_chart(scatter_path, campaign_kind, scenario, scatter_rows)
        chart_files.append(FigureEntry(
            f"{SCENARIO_LABELS.get(scenario, scenario)}: przepustowość względem RSS",
            chart_subtitle(campaign_kind, scenario, "średnia"),
            scatter_path,
        ))

    write_markdown(
        out_dir / "report.md",
        results_dir,
        rows,
        canonical_tables,
        quality,
        ratios,
        thesis_rows,
        recommended_material,
        steady_state_ratios,
        mechanism_notes,
        quality_notes,
        recommended_figures,
        scenario_interpretation,
        hypothesis_verification,
        chapter_map,
        tradeoff_summary,
        long_run_comparison,
        safe_claims,
        limitations,
        draft_paragraphs,
        campaign_config,
        baseline_stress,
        jmh_summary,
        pinning_summary,
        chart_files,
        out_dir,
    )
    write_html(
        out_dir / "index.html",
        results_dir,
        rows,
        canonical_tables,
        quality,
        ratios,
        thesis_rows,
        recommended_material,
        steady_state_ratios,
        mechanism_notes,
        quality_notes,
        recommended_figures,
        scenario_interpretation,
        hypothesis_verification,
        chapter_map,
        tradeoff_summary,
        long_run_comparison,
        safe_claims,
        limitations,
        draft_paragraphs,
        campaign_config,
        baseline_stress,
        jmh_summary,
        pinning_summary,
        chart_files,
        out_dir,
    )

    print(f"Report written to: {out_dir}")
    print(f"HTML: {out_dir / 'index.html'}")
    print(f"Markdown: {out_dir / 'report.md'}")
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Generate benchmark tables, SVG charts and an HTML/Markdown report from result artifacts."
    )
    parser.add_argument(
        "--results-dir",
        type=Path,
        required=True,
        help="Directory containing one campaign or a whole benchmark suite result tree.",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=None,
        help="Output directory. Defaults to reports/<results-dir-name>-report.",
    )
    return parser.parse_args()


def discover_runs(results_dir: Path) -> list[dict[str, Any]]:
    rows = []
    for metadata_path in sorted(results_dir.rglob("run-metadata.json")):
        row = read_run(metadata_path, results_dir)
        if row is not None:
            rows.append(row)
    return rows


def read_run(metadata_path: Path, results_dir: Path) -> dict[str, Any] | None:
    metadata = load_json(metadata_path)
    if not isinstance(metadata, dict):
        return None

    run_dir = metadata_path.parent
    campaign_id = str(nested(metadata, "campaign", "id") or "")
    notes = str(nested(metadata, "run", "notes") or "")
    scenario = str(metadata.get("scenario") or "")
    variant = variant_name(metadata)
    campaign_kind = classify_campaign(campaign_id, notes)
    calibration = is_calibration(campaign_id, notes)

    row: dict[str, Any] = {
        "campaign_kind": campaign_kind,
        "calibration": calibration,
        "campaign_id": campaign_id,
        "scenario": scenario,
        "scenario_label": SCENARIO_LABELS.get(scenario, scenario),
        "variant": variant,
        "application": nested(metadata, "variant", "application"),
        "runtime": nested(metadata, "variant", "runtime"),
        "concurrency_model": nested(metadata, "variant", "concurrencyModel"),
        "repeat": nested(metadata, "campaign", "repeat"),
        "run_id": nested(metadata, "campaign", "runId"),
        "commit": nested(metadata, "run", "commit"),
        "executed_at": nested(metadata, "run", "executedAt"),
        "notes": notes,
        "image_tag": nested(metadata, "environment", "imageTag"),
        "tomcat_worker_threads": nested(metadata, "environment", "tomcatWorkerThreads"),
        "jdbc_pool_max_size": nested(metadata, "environment", "jdbcPoolMaxSize"),
        "r2dbc_pool_max_size": nested(metadata, "environment", "r2dbcPoolMaxSize"),
        "reactive_scheduler_parallelism": nested(metadata, "environment", "reactiveWorkloadSchedulerParallelism"),
        "generator_warmup": nested(metadata, "generator", "warmup"),
        "generator_vus": nested(metadata, "generator", "vus"),
        "generator_warmup_vus": nested(metadata, "generator", "warmupVus"),
        "generator_iterations": nested(metadata, "generator", "iterations"),
        "generator_warmup_iterations": nested(metadata, "generator", "warmupIterations"),
        "generator_duration": nested(metadata, "generator", "duration"),
        "generator_max_duration": nested(metadata, "generator", "maxDuration"),
        "generator_warmup_max_duration": nested(metadata, "generator", "warmupMaxDuration"),
        "generator_mode": nested(metadata, "generator", "mode"),
        "generator_env": nested(metadata, "generator", "env") or {},
        "run_dir": str(run_dir.relative_to(results_dir.parent) if is_relative_to(run_dir, results_dir.parent) else run_dir),
    }

    startup_path = run_dir / "startup.json"
    if startup_path.exists():
        read_startup(row, startup_path)

    k6_path = run_dir / "k6-summary.json"
    if k6_path.exists():
        read_k6(row, k6_path)

    memory_path = run_dir / "memory-summary.json"
    if memory_path.exists():
        read_memory(row, memory_path)

    container_state_path = run_dir / "container-state.json"
    if container_state_path.exists():
        read_container_state(row, container_state_path)

    if scenario == "scenario-07-virtual-thread-pinning":
        read_pinning_run(row, run_dir)

    for field in NUMERIC_FIELDS:
        row.setdefault(field, None)

    row["partial_ok"] = partial_ok(row)
    return row


def read_startup(row: dict[str, Any], path: Path) -> None:
    data = load_json(path)
    row["ready_ms"] = to_float(data.get("startupMsUntilReady"))
    row["first_req_ms"] = to_float(data.get("startupMsUntilFirstRequest"))
    row["first_req_latency_ms"] = to_float(data.get("firstRequestLatencyMs"))
    row["startup_rss_mb"] = kb_to_mb(data.get("rssKbAfterFirstRequest"))


def read_k6(row: dict[str, Any], path: Path) -> None:
    data = load_json(path)
    metrics = data.get("metrics", {}) if isinstance(data, dict) else {}
    row["req_s"] = to_float(nested(metrics, "http_reqs", "rate"))
    row["http_reqs"] = to_float(nested(metrics, "http_reqs", "count"))
    row["latency_avg_ms"] = to_float(nested(metrics, "http_req_duration", "avg"))
    row["latency_p95_ms"] = to_float(nested(metrics, "http_req_duration", "p(95)"))
    row["fail_rate_pct"] = percentage(nested(metrics, "http_req_failed", "value"))
    row["checks_pass_pct"] = percentage(checks_pass_rate(data))


def read_memory(row: dict[str, Any], path: Path) -> None:
    data = load_json(path)
    row["rss_avg_mb"] = kb_to_mb(nested(data, "rssKb", "average"))
    row["rss_p95_mb"] = kb_to_mb(nested(data, "rssKb", "p95"))
    row["rss_samples"] = to_float(data.get("sampleCountMeasured"))
    row["cpu_avg_pct"] = to_float(nested(data, "cpuPercent", "average"))
    row["cpu_p95_pct"] = to_float(nested(data, "cpuPercent", "p95"))
    row["memory_command_exit_code"] = data.get("commandExitCode")


def read_container_state(row: dict[str, Any], path: Path) -> None:
    data = load_json(path)
    if not isinstance(data, dict):
        return
    row["container_state_status"] = data.get("Status")
    row["container_state_running"] = data.get("Running")
    row["container_oom_killed"] = data.get("OOMKilled")
    row["container_exit_code"] = data.get("ExitCode")
    row["container_state_error"] = data.get("Error")


def read_pinning_run(row: dict[str, Any], run_dir: Path) -> None:
    summary_path = run_dir / "pinning-summary.json"
    summary_status = "missing"
    failures = None
    pinned_events = None

    if summary_path.exists():
        try:
            data = load_json(summary_path)
        except (OSError, json.JSONDecodeError):
            summary_status = "invalid"
        else:
            if isinstance(data, dict):
                summary_status = "ok"
                failures = to_float(data.get("failures"))
                pinned_events = to_float(data.get("virtualThreadPinnedEvents"))
            else:
                summary_status = "invalid"

    jfr_status, jfr_size_bytes = jfr_recording_status(run_dir / "pinning.jfr")
    events_status = jfr_events_status(run_dir / "jfr-events.txt")

    row["pinning_summary_status"] = summary_status
    row["pinning_failures"] = failures
    row["pinning_virtual_thread_pinned_events"] = pinned_events
    row["pinning_jfr_status"] = jfr_status
    row["pinning_jfr_size_bytes"] = jfr_size_bytes
    row["pinning_jfr_events_status"] = events_status
    row["pinning_jfr_artifacts_ok"] = jfr_status == "ok" and events_status == "ok"


def jfr_recording_status(path: Path) -> tuple[str, int | None]:
    if not path.exists():
        return ("missing", None)

    try:
        size_bytes = path.stat().st_size
        if size_bytes == 0:
            return ("empty", 0)
        with path.open("rb") as handle:
            header = handle.read(4)
    except OSError:
        return ("unreadable", None)

    if header != b"FLR\x00":
        return ("invalid-header", size_bytes)
    return ("ok", size_bytes)


def jfr_events_status(path: Path) -> str:
    if not path.exists():
        return "missing"

    try:
        text = path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return "unreadable"

    lowered = text.lower()
    if "jfr command not found" in lowered or "jfr recording was not produced" in lowered or lowered.startswith("jfr print:"):
        return "error"
    return "ok"


def discover_jmh_rows(results_dir: Path) -> list[dict[str, Any]]:
    rows = []
    for result_path in sorted(results_dir.rglob("jmh-result.json")):
        metadata = load_optional_json(result_path.parent / "run-metadata.json")
        data = load_json(result_path)
        if not isinstance(data, list):
            continue
        for item in data:
            if not isinstance(item, dict):
                continue
            metric = item.get("primaryMetric") if isinstance(item.get("primaryMetric"), dict) else {}
            params = item.get("params") if isinstance(item.get("params"), dict) else {}
            rows.append(
                {
                    "campaign_kind": classify_campaign(str(nested(metadata, "campaign", "id") or ""), str(nested(metadata, "run", "notes") or "")),
                    "campaign_id": nested(metadata, "campaign", "id"),
                    "scenario": metadata.get("scenario") if isinstance(metadata, dict) else "scenario-04-cpu-jmh",
                    "variant": variant_name(metadata) if isinstance(metadata, dict) else "jmh-jvm",
                    "repeat": nested(metadata, "campaign", "repeat"),
                    "run_id": nested(metadata, "campaign", "runId"),
                    "commit": nested(metadata, "run", "commit"),
                    "benchmark": item.get("benchmark"),
                    "mode": item.get("mode"),
                    "payload_size_kb": to_float(params.get("payloadSizeKb")),
                    "iterations": to_float(params.get("iterations")),
                    "score": to_float(metric.get("score")),
                    "score_error": to_float(metric.get("scoreError")),
                    "score_unit": metric.get("scoreUnit"),
                    "run_dir": str(result_path.parent.relative_to(results_dir.parent) if is_relative_to(result_path.parent, results_dir.parent) else result_path.parent),
                }
            )
    return rows


def build_jmh_summary_rows(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    grouped: dict[tuple[Any, ...], list[dict[str, Any]]] = defaultdict(list)
    for row in rows:
        key = (row.get("campaign_kind"), row.get("scenario"), row.get("benchmark"), row.get("payload_size_kb"), row.get("iterations"), row.get("score_unit"))
        grouped[key].append(row)

    summary = []
    for key, group in sorted(grouped.items(), key=lambda item: tuple(str(part) for part in item[0])):
        scores = numeric_values(row.get("score") for row in group)
        item = {
            "campaign_kind": key[0],
            "scenario": key[1],
            "benchmark": key[2],
            "payload_size_kb": key[3],
            "iterations": key[4],
            "score_unit": key[5],
            "repeats": len(group),
            "campaign_ids": ";".join(sorted({str(row.get("campaign_id")) for row in group if row.get("campaign_id")})),
            "commits": ";".join(sorted({str(row.get("commit")) for row in group if row.get("commit")})),
        }
        add_stats(item, "score", scores)
        summary.append(item)
    return summary


def discover_pinning_rows(results_dir: Path) -> list[dict[str, Any]]:
    rows = []
    run_dirs = {path.parent for path in results_dir.rglob("pinning-summary.json")}
    for metadata_path in results_dir.rglob("run-metadata.json"):
        metadata = load_optional_json(metadata_path)
        if isinstance(metadata, dict) and metadata.get("scenario") == "scenario-07-virtual-thread-pinning":
            run_dirs.add(metadata_path.parent)

    for run_dir in sorted(run_dirs):
        metadata = load_optional_json(run_dir / "run-metadata.json")
        summary_path = run_dir / "pinning-summary.json"
        summary_status = "missing"
        data: dict[str, Any] = {}
        if summary_path.exists():
            try:
                loaded = load_json(summary_path)
            except (OSError, json.JSONDecodeError):
                summary_status = "invalid"
            else:
                if isinstance(loaded, dict):
                    summary_status = "ok"
                    data = loaded
                else:
                    summary_status = "invalid"

        env = nested(metadata, "generator", "env") or {}
        if not isinstance(env, dict):
            env = {}
        latency = data.get("latencyMs") if isinstance(data.get("latencyMs"), dict) else {}
        row = {
            "campaign_kind": classify_campaign(str(nested(metadata, "campaign", "id") or ""), str(nested(metadata, "run", "notes") or "")),
            "campaign_id": nested(metadata, "campaign", "id"),
            "scenario": metadata.get("scenario") if isinstance(metadata, dict) else "scenario-07-virtual-thread-pinning",
            "variant": variant_name(metadata) if isinstance(metadata, dict) else "servlet-virtual-jvm",
            "repeat": nested(metadata, "campaign", "repeat"),
            "run_id": nested(metadata, "campaign", "runId"),
            "commit": nested(metadata, "run", "commit"),
            "mode": data.get("mode") or env.get("MODE"),
            "delay_ms": to_float(data.get("delayMs") or env.get("DELAY_MS")),
            "invocations": to_float(data.get("invocations") or env.get("INVOCATIONS")),
            "concurrency": to_float(data.get("concurrency") or env.get("CONCURRENCY")),
            "successes": to_float(data.get("successes")),
            "failures": to_float(data.get("failures")),
            "latency_avg_ms": to_float(latency.get("average")),
            "latency_median_ms": to_float(latency.get("median")),
            "latency_min_ms": to_float(latency.get("min")),
            "latency_max_ms": to_float(latency.get("max")),
            "virtual_thread_pinned_events": to_float(data.get("virtualThreadPinnedEvents")),
            "summary_status": summary_status,
            "run_dir": str(run_dir.relative_to(results_dir.parent) if is_relative_to(run_dir, results_dir.parent) else run_dir),
        }
        jfr_status, jfr_size_bytes = jfr_recording_status(run_dir / "pinning.jfr")
        row["jfr_status"] = jfr_status
        row["jfr_size_bytes"] = jfr_size_bytes
        row["jfr_events_status"] = jfr_events_status(run_dir / "jfr-events.txt")
        row["partial_ok"] = (
            row["summary_status"] == "ok"
            and row["failures"] == 0
            and row["virtual_thread_pinned_events"] is not None
            and row["jfr_status"] == "ok"
            and row["jfr_events_status"] == "ok"
        )
        rows.append(row)
    return rows


def build_pinning_summary_rows(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    grouped: dict[tuple[Any, ...], list[dict[str, Any]]] = defaultdict(list)
    for row in rows:
        key = (
            row.get("campaign_kind"),
            row.get("scenario"),
            row.get("variant"),
            row.get("mode"),
            row.get("delay_ms"),
            row.get("concurrency"),
            row.get("invocations"),
        )
        grouped[key].append(row)

    summary = []
    for key, group in sorted(grouped.items(), key=lambda item: tuple(str(part) for part in item[0])):
        valid_group = [row for row in group if row.get("partial_ok")]
        item = {
            "campaign_kind": key[0],
            "scenario": key[1],
            "variant": key[2],
            "mode": key[3],
            "delay_ms": key[4],
            "concurrency": key[5],
            "invocations": key[6],
            "repeats": len(group),
            "valid_repeats": len(valid_group),
            "campaign_ids": ";".join(sorted({str(row.get("campaign_id")) for row in group if row.get("campaign_id")})),
            "commits": ";".join(sorted({str(row.get("commit")) for row in group if row.get("commit")})),
        }
        for field in ["successes", "failures", "latency_avg_ms", "latency_median_ms", "latency_min_ms", "latency_max_ms", "virtual_thread_pinned_events"]:
            add_stats(item, field, numeric_values(row.get(field) for row in valid_group))
        summary.append(item)
    return summary


def classify_campaign(campaign_id: str, notes: str) -> str:
    text = f"{campaign_id} {notes}".lower()
    if "pinning" in text:
        return "pinning"
    if "jmh" in text:
        return "jmh"
    if "startup-control" in text:
        return "startup-control"
    if "db-thread-scaling" in text:
        return "db-thread-scaling"
    if "db-pool-scaling" in text:
        return "db-pool-scaling"
    if "http-scaling" in text:
        return "http-scaling"
    if "memory-control" in text:
        return "memory-control"
    if "steady-state" in text:
        return "steady-state"
    if "db-thread-scarcity" in text:
        return "db-thread-scarcity"
    if "cpu-control" in text:
        return "cpu-control"
    if "stress" in text:
        return "stress"
    if "baseline" in text or "raw-results" in text:
        return "baseline"
    return "custom"


def is_calibration(campaign_id: str, notes: str) -> bool:
    return "calibration" in f"{campaign_id} {notes}".lower()


def variant_name(metadata: dict[str, Any]) -> str:
    explicit_name = nested(metadata, "variant", "name")
    if explicit_name:
        return str(explicit_name)
    application = nested(metadata, "variant", "application")
    runtime = nested(metadata, "variant", "runtime")
    concurrency = nested(metadata, "variant", "concurrencyModel")
    if application == "jmh-bench":
        return f"jmh-{runtime}"
    if application == "app-reactive":
        return f"reactive-{runtime}"
    if application == "app-servlet":
        return f"servlet-{concurrency}-{runtime}"
    return "-".join(str(part) for part in [application, concurrency, runtime] if part)


def checks_pass_rate(data: dict[str, Any]) -> float | None:
    metrics_value = nested(data, "metrics", "checks", "value")
    if metrics_value is not None:
        return to_float(metrics_value)

    root_checks = nested(data, "root_group", "checks")
    if not isinstance(root_checks, dict):
        return None

    passes = 0
    fails = 0
    for check in root_checks.values():
        if isinstance(check, dict):
            passes += int(check.get("passes") or 0)
            fails += int(check.get("fails") or 0)
    total = passes + fails
    if total == 0:
        return None
    return passes / total


def aggregate(rows: list[dict[str, Any]], include_campaign: bool) -> list[dict[str, Any]]:
    grouped: dict[tuple[Any, ...], list[dict[str, Any]]] = defaultdict(list)
    for row in rows:
        key_parts: list[Any] = [row["campaign_kind"], row["calibration"]]
        if include_campaign:
            key_parts.append(row["campaign_id"])
        key_parts.extend([row["scenario"], row["variant"]])
        grouped[tuple(key_parts)].append(row)

    result = []
    for key, group in grouped.items():
        key_index = 0
        item = {
            "campaign_kind": key[key_index],
            "calibration": key[key_index + 1],
        }
        key_index += 2
        if include_campaign:
            item["campaign_id"] = key[key_index]
            key_index += 1
        item["scenario"] = key[key_index]
        item["scenario_label"] = SCENARIO_LABELS.get(key[key_index], key[key_index])
        item["variant"] = key[key_index + 1]
        item["repeats"] = len(group)
        item["campaign_ids"] = ";".join(sorted({str(row["campaign_id"]) for row in group}))
        item["commits"] = ";".join(sorted({str(row["commit"]) for row in group if row.get("commit")}))
        item["image_tags"] = ";".join(sorted({str(row["image_tag"]) for row in group if row.get("image_tag")}))

        for field in NUMERIC_FIELDS:
            values = numeric_values(row.get(field) for row in group)
            add_stats(item, field, values)

        result.append(item)

    return sorted(result, key=summary_sort_key)


def add_stats(item: dict[str, Any], field: str, values: list[float]) -> None:
    if not values:
        item[f"{field}_avg"] = None
        item[f"{field}_median"] = None
        item[f"{field}_min"] = None
        item[f"{field}_max"] = None
        item[f"{field}_sd"] = None
        item[f"{field}_cv_pct"] = None
        return

    average = statistics.fmean(values)
    sd = statistics.stdev(values) if len(values) > 1 else 0.0
    item[f"{field}_avg"] = average
    item[f"{field}_median"] = statistics.median(values)
    item[f"{field}_min"] = min(values)
    item[f"{field}_max"] = max(values)
    item[f"{field}_sd"] = sd
    item[f"{field}_cv_pct"] = (sd / average * 100) if average else None


def select_summary(summary: list[dict[str, Any]], campaign_kind: str, scenario: str) -> list[dict[str, Any]]:
    return [
        row
        for row in summary
        if row["campaign_kind"] == campaign_kind
        and not row["calibration"]
        and row["scenario"] == scenario
    ]


def select_run_rows(rows: list[dict[str, Any]], campaign_kind: str, scenario: str) -> list[dict[str, Any]]:
    return [
        row
        for row in rows
        if row["campaign_kind"] == campaign_kind
        and not row["calibration"]
        and row["scenario"] == scenario
    ]


def build_thesis_rows(summary: list[dict[str, Any]], ratios: list[dict[str, Any]]) -> list[dict[str, Any]]:
    return [
        {
            "thesis": "Native Image znacząco poprawia cold start",
            "canonical_source": "baseline / scenario-01-startup",
            "result": "median JVM/native ready ratio: "
            + ", ".join(
                [
                    f"platform {ratio_value(ratios, 'servlet-platform: JVM ready / Native ready', 'baseline', 'scenario-01-startup')}",
                    f"virtual {ratio_value(ratios, 'servlet-virtual: JVM ready / Native ready', 'baseline', 'scenario-01-startup')}",
                    f"reactive {ratio_value(ratios, 'reactive: JVM ready / Native ready', 'baseline', 'scenario-01-startup')}",
                ]
            ),
            "assessment": "potwierdzona",
            "notes": "Niższy czas ready dla native jest głównym wynikiem startup.",
        },
        {
            "thesis": "Native Image istotnie zmniejsza początkowy RSS",
            "canonical_source": "baseline / scenario-01-startup",
            "result": "median JVM/native RSS ratio: "
            + ", ".join(
                [
                    f"platform {ratio_value(ratios, 'servlet-platform: JVM RSS / Native RSS', 'baseline', 'scenario-01-startup')}",
                    f"virtual {ratio_value(ratios, 'servlet-virtual: JVM RSS / Native RSS', 'baseline', 'scenario-01-startup')}",
                    f"reactive {ratio_value(ratios, 'reactive: JVM RSS / Native RSS', 'baseline', 'scenario-01-startup')}",
                ]
            ),
            "assessment": "potwierdzona",
            "notes": "RSS startup jest lepszym głównym dowodem footprintu niż mixed workload.",
        },
        {
            "thesis": "Virtual threads pomagają przy blokującym DB I/O, gdy limitem są platform threads",
            "canonical_source": "db-thread-scarcity / scenario-02-db-io",
            "result": "virtual/platform throughput: "
            + ", ".join(
                [
                    f"JVM {ratio_value(ratios, 'virtual-jvm / platform-jvm throughput', 'db-thread-scarcity', 'scenario-02-db-io')}",
                    f"native {ratio_value(ratios, 'virtual-native / platform-native throughput', 'db-thread-scarcity', 'scenario-02-db-io')}",
                ]
            ),
            "assessment": "potwierdzona",
            "notes": "Ten test celowo izoluje ograniczoną pulę workerów platformowych.",
        },
        {
            "thesis": "Model reaktywny może pomagać w scenariuszach zdominowanych oczekiwaniem, ale jego wynik względem virtual zależy od scenariusza",
            "canonical_source": "db-thread-scarcity / scenario-02-db-io oraz stress / scenario-03-http-fanout",
            "result": "reactive/platform throughput: "
            + ", ".join(
                [
                    f"DB JVM {ratio_value(ratios, 'reactive-jvm / platform-jvm throughput', 'db-thread-scarcity', 'scenario-02-db-io')}",
                    f"HTTP JVM {ratio_value(ratios, 'reactive-jvm / platform-jvm throughput', 'stress', 'scenario-03-http-fanout')}",
                ]
            ),
            "assessment": "potwierdzona częściowo",
            "notes": "Wniosek dotyczy konkretnej nieblokującej implementacji; bezpośrednie porównanie z virtual zależy od scenariusza i bibliotek.",
        },
        {
            "thesis": "Virtual threads nie przyspieszają samej pracy CPU",
            "canonical_source": "cpu-control / scenario-04-cpu-bound",
            "result": "virtual/platform JVM throughput: "
            + ratio_value(ratios, "cpu-control virtual-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound")
            + ", reactive/platform JVM throughput: "
            + ratio_value(ratios, "cpu-control reactive-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound"),
            "assessment": "potwierdzona",
            "notes": "Wartości blisko 1.0 oznaczają brak magicznego przyspieszenia CPU przez model wątków.",
        },
        {
            "thesis": "Native Image nie gwarantuje wyższego throughputu długotrwałej usługi",
            "canonical_source": "baseline / scenario-05-memory-bound",
            "result": "native/JVM memory-bound throughput: "
            + ", ".join(
                [
                    f"platform {ratio_value(ratios, 'servlet-platform: Native / JVM memory-bound throughput', 'baseline', 'scenario-05-memory-bound')}",
                    f"virtual {ratio_value(ratios, 'servlet-virtual: Native / JVM memory-bound throughput', 'baseline', 'scenario-05-memory-bound')}",
                    f"reactive {ratio_value(ratios, 'reactive: Native / JVM memory-bound throughput', 'baseline', 'scenario-05-memory-bound')}",
                ]
            ),
            "assessment": "potwierdzona",
            "notes": "Wartości poniżej 1.0 pokazują przewagę JVM/JIT w workloadzie alokacyjnym.",
        },
    ]


def build_recommended_material_rows(pinning_summary: list[dict[str, Any]]) -> list[dict[str, Any]]:
    pinning_event_counts = numeric_values(row.get("virtual_thread_pinned_events_avg") for row in pinning_summary)
    has_pinning_events = any(value > 0 for value in pinning_event_counts)
    pinning_reason = (
        "Java 21 legacy probe potwierdza pinning dla sync-bad, a Java 25 pozostaje bez zdarzeń dla synchronizacji."
        if has_pinning_events
        else "Przebiegi są poprawne, ale brak zdarzeń VirtualThreadPinned ogranicza siłę wniosku."
    )
    return [
        {
            "material": "baseline: scenario-01..06",
            "recommendation": "pokazać w głównym tekście",
            "reason": "Podstawowa macierz porównawcza JVM/native oraz platform/virtual/reactive.",
        },
        {
            "material": "startup-summary + startup-control",
            "recommendation": "pokazać w głównym tekście",
            "reason": "Najczytelniejszy wynik Native Image: krótszy czas gotowości i niższy początkowy RSS.",
        },
        {
            "material": "db-thread-scarcity",
            "recommendation": "pokazać w głównym tekście",
            "reason": "Izoluje warunki, w których blokujące DB I/O ogranicza pula platformowych workerów.",
        },
        {
            "material": "db-thread-scaling + db-pool-scaling",
            "recommendation": "pokazać w dyskusji wyników",
            "reason": "Wyjaśnia, kiedy przewaga virtual/reactive wynika z workerów, a kiedy zanika przez DB pool.",
        },
        {
            "material": "http-fanout-stress + http-scaling",
            "recommendation": "pokazać w głównym tekście",
            "reason": "Najmocniej pokazuje wpływ modeli współbieżności w obciążeniu zdominowanym oczekiwaniem HTTP.",
        },
        {
            "material": "cpu-control + steady-state CPU",
            "recommendation": "pokazać syntetycznie",
            "reason": "Kontrola negatywna: modele współbieżności nie zwiększają dostępnej mocy CPU.",
        },
        {
            "material": "memory-bound + memory-control + steady-state memory",
            "recommendation": "pokazać w głównym tekście i omówić ostrożnie",
            "reason": "Pokazuje przewagę JVM/JIT nad Native Image oraz nieoczekiwaną przewagę VT pod współbieżnością.",
        },
        {
            "material": "steady-state HTTP/CPU/memory",
            "recommendation": "pokazać jako kontrolę usług długotrwałych",
            "reason": "Sprawdza, czy główne zależności utrzymują się po 120s rozgrzewki i 300s pomiaru.",
        },
        {
            "material": "mixed-baseline + mixed-stress",
            "recommendation": "pokazać syntetycznie",
            "reason": "Scenariusz realistyczny jest pomocniczy, bo łączy kilka mechanizmów naraz.",
        },
        {
            "material": "JMH",
            "recommendation": "krótka wzmianka, pełna tabela w załączniku",
            "reason": "Referencja dla czystej pracy CPU, ale nie zastępuje testu aplikacyjnego.",
        },
        {
            "material": "pinning",
            "recommendation": "załącznik albo eksperyment dodatkowy",
            "reason": pinning_reason,
        },
        {
            "material": "calibration, runs.csv, raw logs",
            "recommendation": "nie eksponować w głównym tekście",
            "reason": "Artefakty odtwarzalności i kontroli jakości, nie właściwe wyniki badawcze.",
        },
    ]


def build_steady_state_ratio_rows(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    scenario_order = [
        "scenario-03-http-fanout",
        "scenario-04-cpu-bound",
        "scenario-05-memory-bound",
    ]
    pairs = [
        ("virtual/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
        ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
        ("virtual/platform native", "servlet-virtual-native", "servlet-platform-native"),
        ("reactive/platform native", "reactive-native", "servlet-platform-native"),
        ("native/JVM platform", "servlet-platform-native", "servlet-platform-jvm"),
        ("native/JVM virtual", "servlet-virtual-native", "servlet-virtual-jvm"),
        ("native/JVM reactive", "reactive-native", "reactive-jvm"),
    ]
    result = []
    for scenario in scenario_order:
        for relation, numerator, denominator in pairs:
            value = summary_ratio(rows, scenario, numerator, denominator, "req_s_avg")
            result.append(
                {
                    "scenario": scenario,
                    "relation": relation,
                    "metric": "req_s_avg",
                    "value": format_ratio_number(value),
                    "interpretation": steady_state_interpretation(scenario, relation, value),
                }
            )
    return result


def build_mechanism_notes(canonical_tables: dict[str, list[dict[str, Any]]]) -> list[dict[str, Any]]:
    db_thread = canonical_tables.get("db-thread-scaling", [])
    db_pool = canonical_tables.get("db-pool-scaling", [])
    http = canonical_tables.get("http-scaling", [])
    memory = canonical_tables.get("memory-control", [])
    startup = canonical_tables.get("startup-control", [])
    steady = canonical_tables.get("steady-state", [])

    return [
        {
            "control": "startup-control",
            "observed_signal": startup_signal(startup),
            "interpretation": "Kontrola z pięcioma powtórzeniami potwierdza przewagę Native Image w czasie gotowości i początkowym RSS.",
        },
        {
            "control": "db-thread-scaling",
            "observed_signal": ratio_series(db_thread, "platform_tomcat_threads", "servlet-virtual-jvm", "servlet-platform-jvm"),
            "interpretation": "Przewaga VT jest największa przy małej liczbie workerów i znika po usunięciu tego ograniczenia.",
        },
        {
            "control": "db-pool-scaling",
            "observed_signal": ratio_series(db_pool, "db_pool", "servlet-virtual-jvm", "servlet-platform-jvm"),
            "interpretation": "Gdy wspólnym ograniczeniem jest pula DB, zmiana modelu wątków nie daje trwałej przewagi.",
        },
        {
            "control": "http-scaling",
            "observed_signal": "VT/platform: "
            + ratio_series(http, "vus", "servlet-virtual-jvm", "servlet-platform-jvm")
            + "; reactive/platform: "
            + ratio_series(http, "vus", "reactive-jvm", "servlet-platform-jvm"),
            "interpretation": "Platformowy wariant nasyca się przy blokującym oczekiwaniu HTTP, natomiast VT i reactive utrzymują większą przepustowość.",
        },
        {
            "control": "memory-control",
            "observed_signal": ratio_series(memory, "vus", "servlet-virtual-jvm", "servlet-platform-jvm"),
            "interpretation": "Przy VUS=1 VT i platform są praktycznie równe; przewaga VT pojawia się dopiero przy współbieżności.",
        },
        {
            "control": "steady-state",
            "observed_signal": steady_state_signal(steady),
            "interpretation": "Dłuższa rozgrzewka i pomiar nie unieważniają głównych wniosków z kampanii bazowych i kontrolnych.",
        },
    ]


def build_quality_notes(quality: list[dict[str, Any]]) -> list[dict[str, Any]]:
    notes = []
    if any(row.get("severity") == "error" for row in quality):
        notes.append(
            {
                "area": "Błędy jakościowe",
                "finding": "W raporcie wykryto co najmniej jeden błąd jakościowy.",
                "consequence": "Takie przebiegi należy przeanalizować przed wykorzystaniem w głównych wnioskach.",
            }
        )
    if any(str(row.get("check", "")).startswith("high-startup") for row in quality):
        notes.append(
            {
                "area": "Startup Native Image",
                "finding": "Część wariantów natywnych ma wysoką zmienność czasu gotowości lub początkowego RSS.",
                "consequence": "W tekście pracy należy opierać się na medianie i zaznaczyć wpływ stanu hosta/cache.",
            }
        )
    if any(row.get("check") == "startup-first-repeat-startup_rss_mb-gap" for row in quality):
        notes.append(
            {
                "area": "Pierwsze powtórzenie startup",
                "finding": "Pierwszy repeat RSS wariantów natywnych różni się od mediany kolejnych powtórzeń.",
                "consequence": "Pierwszy start warto interpretować jako osobną obserwację zimnego środowiska.",
            }
        )
    if any(row.get("check") == "low-rss-samples" for row in quality):
        notes.append(
            {
                "area": "Mixed workload RSS",
                "finding": "Szybkie przebiegi mixed-native mają małą liczbę próbek RSS.",
                "consequence": "RSS w scenariuszu mixed należy traktować pomocniczo, a nie jako główny dowód footprintu.",
            }
        )
    if any(row.get("check") == "high-throughput-cv" and row.get("campaign_kind") == "steady-state" for row in quality):
        notes.append(
            {
                "area": "HTTP steady-state reactive-native",
                "finding": "Reactive-native w HTTP steady-state ma wysoką zmienność przepustowości.",
                "consequence": "Ten wariant warto opisać ostrożnie; stabilniejszy jest wniosek o przewadze VT/reactive nad platform.",
            }
        )
    if not notes:
        notes.append(
            {
                "area": "Jakość danych",
                "finding": "Nie wykryto ostrzeżeń ani błędów jakościowych.",
                "consequence": "Raport nie wskazuje dodatkowych ograniczeń poza typowymi ograniczeniami środowiska eksperymentalnego.",
            }
        )
    return notes


def build_recommended_figure_rows() -> list[dict[str, Any]]:
    return [
        {"figure": "figures/startup-ready.svg", "recommended_use": "główny tekst", "reason": "Najczytelniejszy wykres czasu gotowości."},
        {"figure": "figures/startup-rss.svg", "recommended_use": "główny tekst", "reason": "Najczytelniejszy wykres początkowego footprintu RSS."},
        {"figure": "figures/db-thread-scarcity-throughput.svg", "recommended_use": "główny tekst", "reason": "Pokazuje przewagę VT/reactive przy ograniczonej puli workerów."},
        {"figure": "figures/db-thread-scarcity-p95.svg", "recommended_use": "główny tekst", "reason": "Uzupełnia throughput o percentyl opóźnień."},
        {"figure": "figures/http-fanout-stress-throughput.svg", "recommended_use": "główny tekst", "reason": "Najmocniejszy wykres network-bound pod wysokim obciążeniem."},
        {"figure": "figures/http-fanout-stress-p95.svg", "recommended_use": "główny tekst", "reason": "Pokazuje koszt opóźnień platformowego wariantu HTTP."},
        {"figure": "figures/cpu-control-throughput.svg", "recommended_use": "główny tekst", "reason": "Kontrola negatywna dla modeli współbieżności w CPU-bound."},
        {"figure": "figures/memory-bound-throughput.svg", "recommended_use": "główny tekst", "reason": "Pokazuje przewagę JVM/JIT nad Native Image w workloadzie alokacyjnym."},
        {"figure": "figures/steady-state-http-throughput.svg", "recommended_use": "główny tekst lub dyskusja", "reason": "Pokazuje, że wniosek HTTP utrzymuje się po dłuższej rozgrzewce."},
        {"figure": "figures/steady-state-cpu-throughput.svg", "recommended_use": "dyskusja", "reason": "Potwierdza neutralność VT/reactive w CPU-bound po dłuższym pomiarze."},
        {"figure": "figures/steady-state-memory-throughput.svg", "recommended_use": "dyskusja", "reason": "Potwierdza wniosek o memory-bound po dłuższej pracy."},
        {"figure": "figures/ratio-virtual-reactive-vs-platform-dla-i-o.svg", "recommended_use": "podsumowanie wyników", "reason": "Syntetyzuje najważniejsze przewagi w I/O."},
        {"figure": "figures/ratio-cpu-i-memory-trade-offs.svg", "recommended_use": "podsumowanie wyników", "reason": "Syntetyzuje ograniczenia VT i Native Image poza I/O."},
    ]


def summary_ratio(
    rows: list[dict[str, Any]],
    scenario: str,
    numerator_variant: str,
    denominator_variant: str,
    metric: str,
) -> float | None:
    by_variant = {
        row.get("variant"): row
        for row in rows
        if row.get("scenario") == scenario
    }
    numerator = by_variant.get(numerator_variant, {}).get(metric)
    denominator = by_variant.get(denominator_variant, {}).get(metric)
    return safe_ratio(numerator, denominator)


def format_ratio_number(value: float | None) -> str:
    if value is None:
        return "n/a"
    return f"{format_number(value)}x"


def steady_state_interpretation(scenario: str, relation: str, value: float | None) -> str:
    if value is None:
        return "Brak pełnej pary wyników dla tej relacji."
    if scenario == "scenario-03-http-fanout":
        if value >= 2.0:
            return "Przewaga utrzymuje się w dłuższym pomiarze HTTP, więc nie wynika wyłącznie z krótkiej rozgrzewki."
        if value >= 0.9:
            return "Wynik jest zbliżony; steady-state ogranicza interpretację przewagi w tej relacji."
        return "W dłuższym pomiarze relacja wypada słabiej niż wariant odniesienia."
    if scenario == "scenario-04-cpu-bound":
        if relation.startswith(("virtual/platform", "reactive/platform")) and 0.95 <= value <= 1.05:
            return "Wynik bliski 1.0x potwierdza, że model współbieżności nie zwiększa dostępnej mocy CPU."
        if relation.startswith("native/JVM") and value < 1.0:
            return "Native Image pozostaje wolniejszy od JVM/JIT w pracy procesorowej."
        return "Relacja CPU-bound wymaga ostrożnej interpretacji względem kontroli JMH i limitu CPU."
    if scenario == "scenario-05-memory-bound":
        if relation.startswith("native/JVM") and value < 0.5:
            return "Dłuższy pomiar potwierdza przewagę JVM/JIT w obciążeniu alokacyjnym."
        if relation.startswith("virtual/platform") and value > 1.2:
            return "Przewaga VT utrzymuje się także po dłuższej rozgrzewce, ale nie wynika bezpośrednio z większej mocy pamięciowej."
        if 0.9 <= value <= 1.1:
            return "Wynik jest zbliżony i nie powinien być traktowany jako wyraźna przewaga."
    return "Relacja uzupełnia interpretację wyników steady-state."


def ratio_series(
    rows: list[dict[str, Any]],
    key_column: str,
    numerator_variant: str,
    denominator_variant: str,
    metric: str = "req_s_avg",
) -> str:
    grouped: dict[Any, dict[str, dict[str, Any]]] = defaultdict(dict)
    for row in rows:
        key = row.get(key_column)
        variant = row.get("variant")
        if key is None or variant is None:
            continue
        grouped[key][variant] = row

    parts = []
    for key in sorted(grouped, key=natural_sort_key):
        group = grouped[key]
        value = safe_ratio(
            group.get(numerator_variant, {}).get(metric),
            group.get(denominator_variant, {}).get(metric),
        )
        parts.append(f"{key}={format_ratio_number(value)}")
    return ", ".join(parts) if parts else "n/a"


def startup_signal(rows: list[dict[str, Any]]) -> str:
    ready_parts = []
    rss_parts = []
    for prefix, label in [
        ("servlet-platform", "platform"),
        ("servlet-virtual", "virtual"),
        ("reactive", "reactive"),
    ]:
        ready_parts.append(
            f"{label} ready={format_ratio_number(summary_ratio(rows, 'scenario-01-startup', f'{prefix}-jvm', f'{prefix}-native', 'ready_ms_median'))}"
        )
        rss_parts.append(
            f"{label} RSS={format_ratio_number(summary_ratio(rows, 'scenario-01-startup', f'{prefix}-jvm', f'{prefix}-native', 'startup_rss_mb_median'))}"
        )
    return "; ".join(["; ".join(ready_parts), "; ".join(rss_parts)])


def steady_state_signal(rows: list[dict[str, Any]]) -> str:
    signals = [
        (
            "HTTP VT/platform JVM",
            summary_ratio(rows, "scenario-03-http-fanout", "servlet-virtual-jvm", "servlet-platform-jvm", "req_s_avg"),
        ),
        (
            "HTTP reactive/platform JVM",
            summary_ratio(rows, "scenario-03-http-fanout", "reactive-jvm", "servlet-platform-jvm", "req_s_avg"),
        ),
        (
            "CPU VT/platform JVM",
            summary_ratio(rows, "scenario-04-cpu-bound", "servlet-virtual-jvm", "servlet-platform-jvm", "req_s_avg"),
        ),
        (
            "memory native/JVM platform",
            summary_ratio(rows, "scenario-05-memory-bound", "servlet-platform-native", "servlet-platform-jvm", "req_s_avg"),
        ),
        (
            "memory VT/platform JVM",
            summary_ratio(rows, "scenario-05-memory-bound", "servlet-virtual-jvm", "servlet-platform-jvm", "req_s_avg"),
        ),
    ]
    return ", ".join(f"{label}={format_ratio_number(value)}" for label, value in signals)


def natural_sort_key(value: Any) -> tuple[int, float | str]:
    number = to_float(value)
    if number is None:
        return (1, str(value))
    return (0, number)


def build_scenario_interpretation_rows(
    canonical_tables: dict[str, list[dict[str, Any]]],
    ratios: list[dict[str, Any]],
    baseline_stress: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    startup = canonical_tables.get("startup-summary", [])
    db_baseline = canonical_tables.get("db-baseline", [])
    db_scarcity = canonical_tables.get("db-thread-scarcity", [])
    db_thread = canonical_tables.get("db-thread-scaling", [])
    db_pool = canonical_tables.get("db-pool-scaling", [])
    http_baseline = canonical_tables.get("http-fanout-baseline", [])
    http_stress = canonical_tables.get("http-fanout-stress", [])
    http_scaling = canonical_tables.get("http-scaling", [])
    cpu_control = canonical_tables.get("cpu-control", [])
    memory = canonical_tables.get("memory-bound", [])
    memory_control = canonical_tables.get("memory-control", [])
    mixed_baseline = canonical_tables.get("mixed-baseline", [])
    mixed_stress = canonical_tables.get("mixed-stress", [])
    steady = canonical_tables.get("steady-state", [])

    return [
        {
            "scenario": "Zimny start",
            "source_tables": "startup-summary, startup-control",
            "observed_result": "Native/JVM ready: "
            + ", ".join(
                [
                    f"platform {ratio_value(ratios, 'servlet-platform: JVM ready / Native ready', 'baseline', 'scenario-01-startup')}",
                    f"virtual {ratio_value(ratios, 'servlet-virtual: JVM ready / Native ready', 'baseline', 'scenario-01-startup')}",
                    f"reactive {ratio_value(ratios, 'reactive: JVM ready / Native ready', 'baseline', 'scenario-01-startup')}",
                ]
            )
            + "; Native/JVM RSS: "
            + ", ".join(
                [
                    f"platform {ratio_value(ratios, 'servlet-platform: JVM RSS / Native RSS', 'baseline', 'scenario-01-startup')}",
                    f"virtual {ratio_value(ratios, 'servlet-virtual: JVM RSS / Native RSS', 'baseline', 'scenario-01-startup')}",
                    f"reactive {ratio_value(ratios, 'reactive: JVM RSS / Native RSS', 'baseline', 'scenario-01-startup')}",
                ]
            )
            + f"; lowest ready {best_metric_text(startup, 'scenario-01-startup', 'ready_ms_median', 'ms', lower_is_better=True)}",
            "alignment": "zgodny z oczekiwaniami",
            "interpretation": "Kompilacja AOT eliminuje koszt startu JVM, ładowania klas i dojrzewania kodu JIT w fazie gotowości aplikacji.",
            "writing_use": "Rozdz. 7.2 oraz 8.1-8.2 jako główny dowód przewagi Native Image w krótkotrwałym uruchomieniu.",
            "caveat": "Ze względu na ostrzeżenia zmienności startup należy preferować mediany i osobno wspomnieć różnicę pierwszego powtórzenia.",
        },
        {
            "scenario": "DB I/O - baseline",
            "source_tables": "db-baseline",
            "observed_result": relation_summary(
                db_baseline,
                "scenario-02-db-io",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("VT/platform native", "servlet-virtual-native", "servlet-platform-native"),
                    ("reactive/platform native", "reactive-native", "servlet-platform-native"),
                ],
            ),
            "alignment": "częściowo zgodny",
            "interpretation": "Przy umiarkowanym obciążeniu sama obecność operacji DB nie wystarczyła, aby platformowa pula workerów była zawsze dominującym ograniczeniem.",
            "writing_use": "Rozdz. 7.3 jako wynik bazowy; w dyskusji zestawić z kontrolami scarcity i pool-scaling.",
            "caveat": "Słabszy wynik reactive w baseline dotyczy konkretnego stosu WebFlux/R2DBC i nie powinien być uogólniany na każdy system reaktywny.",
        },
        {
            "scenario": "DB I/O - thread scarcity",
            "source_tables": "db-thread-scarcity",
            "observed_result": relation_summary(
                db_scarcity,
                "scenario-02-db-io",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("VT/platform native", "servlet-virtual-native", "servlet-platform-native"),
                    ("reactive/platform native", "reactive-native", "servlet-platform-native"),
                ],
            ),
            "alignment": "wyraźnie zgodny z oczekiwaniami",
            "interpretation": "Kontrolowane ograniczenie platformowych workerów ujawniło mechanizm, w którym VT i reactive obsługują więcej operacji oczekujących bez zajmowania tej samej liczby wątków platformowych.",
            "writing_use": "Rozdz. 7.5 i 8.4 jako główny eksperyment potwierdzający hipotezę dla blokującego I/O.",
            "caveat": "Wniosek jest warunkowy: dotyczy konfiguracji, w której limitem jest pula workerów, a nie pula połączeń DB.",
        },
        {
            "scenario": "DB I/O - skalowanie workerów",
            "source_tables": "db-thread-scaling",
            "observed_result": "VT/platform JVM throughput przy Tomcat workers: "
            + ratio_series(db_thread, "platform_tomcat_threads", "servlet-virtual-jvm", "servlet-platform-jvm"),
            "alignment": "wyjaśnia mechanizm",
            "interpretation": "Przewaga VT maleje wraz ze zwiększaniem liczby workerów platformowych, co wskazuje, że wcześniejszy efekt wynikał z ograniczenia zasobu, a nie z uniwersalnej przewagi modelu.",
            "writing_use": "Rozdz. 8.4 jako argument, że hipotezę należy formułować warunkowo.",
            "caveat": "Przy większej liczbie workerów throughput platform może być porównywalny lub wyższy, więc nie należy pisać, że VT zawsze wygrywają w DB I/O.",
        },
        {
            "scenario": "DB I/O - skalowanie puli DB",
            "source_tables": "db-pool-scaling",
            "observed_result": "VT/platform JVM throughput przy DB pool: "
            + ratio_series(db_pool, "db_pool", "servlet-virtual-jvm", "servlet-platform-jvm"),
            "alignment": "kontrpróba wobec prostego oczekiwania",
            "interpretation": "Gdy wspólnym ograniczeniem staje się pula połączeń lub przepustowość bazy, dodatkowa współbieżność po stronie aplikacji nie zwiększa trwałej przepustowości.",
            "writing_use": "Rozdz. 8.4 i 8.10 jako ograniczenie uogólnienia wyników DB.",
            "caveat": "Nie należy dostrajać DB stress tylko po to, aby VT wygrywały; ten wynik jest istotnym ograniczeniem mechanizmu.",
        },
        {
            "scenario": "DB I/O - stress",
            "source_tables": "baseline-vs-stress",
            "observed_result": stress_shift_summary(baseline_stress, "scenario-02-db-io"),
            "alignment": "częściowo odwrotny od prostego oczekiwania",
            "interpretation": "Pod większym obciążeniem przepustowość DB spadała u wariantów blokujących, a opóźnienia rosły, co pokazuje nasycenie zasobów współdzielonych.",
            "writing_use": "Rozdz. 7.4 i 8.4 jako uzupełnienie, że DB stress nie jest czystym testem liczby wątków.",
            "caveat": "Interpretacja wymaga zestawienia z db-pool-scaling, ponieważ ograniczeniem może być DB pool lub sama baza.",
        },
        {
            "scenario": "HTTP fan-out - baseline",
            "source_tables": "http-fanout-baseline",
            "observed_result": relation_summary(
                http_baseline,
                "scenario-03-http-fanout",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("VT/platform native", "servlet-virtual-native", "servlet-platform-native"),
                    ("reactive/platform native", "reactive-native", "servlet-platform-native"),
                ],
            ),
            "alignment": "w większości zgodny",
            "interpretation": "Oczekiwanie na odpowiedzi upstream sprzyja modelom współbieżności niewiążącym jednego platformowego workera z całym czasem oczekiwania.",
            "writing_use": "Rozdz. 7.3 jako łagodniejsza wersja efektu widocznego w stress i steady-state.",
            "caveat": "W baseline Native Image ma wysoki throughput także dla platform, dlatego przewaga modelu współbieżności jest mniej jednoznaczna niż w stress.",
        },
        {
            "scenario": "HTTP fan-out - stress",
            "source_tables": "http-fanout-stress",
            "observed_result": relation_summary(
                http_stress,
                "scenario-03-http-fanout",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("VT/platform native", "servlet-virtual-native", "servlet-platform-native"),
                    ("reactive/platform native", "reactive-native", "servlet-platform-native"),
                ],
            ),
            "alignment": "wyraźnie zgodny z oczekiwaniami",
            "interpretation": "Jest to najczytelniejszy scenariusz network-bound: platformowy wariant nasyca workery blokującym oczekiwaniem, a VT/reactive utrzymują znacznie większą przepustowość.",
            "writing_use": "Rozdz. 7.4, 8.4 i 8.5 jako główny dowód przewagi modeli obsługujących dużą liczbę operacji oczekujących.",
            "caveat": "W native reaktywny wariant jest efektywny pamięciowo, ale throughput i p95 zależą od konkretnego przebiegu.",
        },
        {
            "scenario": "HTTP fan-out - skalowanie VUS",
            "source_tables": "http-scaling",
            "observed_result": "VT/platform JVM: "
            + ratio_series(http_scaling, "vus", "servlet-virtual-jvm", "servlet-platform-jvm")
            + "; reactive/platform JVM: "
            + ratio_series(http_scaling, "vus", "reactive-jvm", "servlet-platform-jvm"),
            "alignment": "wyjaśnia punkt nasycenia",
            "interpretation": "Platformowy wariant utrzymuje prawie stałą przepustowość przy rosnącym VUS, natomiast VT i reactive skalują się do wyższej liczby równoległych oczekiwań.",
            "writing_use": "Rozdz. 8.4-8.5 jako mechaniczne wyjaśnienie wyniku HTTP stress.",
            "caveat": "Skalowanie dotyczy kontrolowanego opóźnienia upstream, a nie pełnego spektrum opóźnień sieciowych.",
        },
        {
            "scenario": "CPU-bound",
            "source_tables": "cpu-control, steady-state",
            "observed_result": relation_summary(
                cpu_control,
                "scenario-04-cpu-bound",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("native/JVM platform", "servlet-platform-native", "servlet-platform-jvm"),
                    ("native/JVM virtual", "servlet-virtual-native", "servlet-virtual-jvm"),
                ],
            ),
            "alignment": "zgodny z oczekiwaniami",
            "interpretation": "Modele współbieżności pozostają blisko 1.0x, ponieważ test ogranicza dostępna moc CPU, a nie liczba operacji oczekujących.",
            "writing_use": "Rozdz. 7.6 i 8.6 jako kontrola negatywna dla VT/reactive oraz argument o przewadze JIT w części obliczeniowej.",
            "caveat": "Wniosek dotyczy aplikacyjnego endpointu CPU-bound i powinien być zestawiony z JMH jako referencją mikrobenchmarkową.",
        },
        {
            "scenario": "Memory-bound",
            "source_tables": "memory-bound, memory-control, steady-state",
            "observed_result": relation_summary(
                memory,
                "scenario-05-memory-bound",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("native/JVM platform", "servlet-platform-native", "servlet-platform-jvm"),
                    ("native/JVM virtual", "servlet-virtual-native", "servlet-virtual-jvm"),
                ],
            ),
            "alignment": "częściowo zgodny, częściowo nieoczekiwany",
            "interpretation": "JVM/JIT uzyskuje wyraźnie wyższy throughput niż Native Image, natomiast przewaga VT pojawia się dopiero przy współbieżności i wymaga ostrożnej interpretacji.",
            "writing_use": "Rozdz. 7.9, 8.7 i 8.10 jako przykład, że wynik zależy od dominującego zasobu i metryk.",
            "caveat": "Przewaga VT w memory-bound nie dowodzi, że VT przyspieszają pamięć; możliwe są efekty kolejkowania, planowania i GC.",
        },
        {
            "scenario": "Memory-bound - kontrola VUS",
            "source_tables": "memory-control",
            "observed_result": "VT/platform JVM throughput przy VUS: "
            + ratio_series(memory_control, "vus", "servlet-virtual-jvm", "servlet-platform-jvm"),
            "alignment": "wyjaśnia wynik nieoczekiwany",
            "interpretation": "Przy VUS=1 warianty platform i VT są praktycznie równe, a różnica pojawia się pod współbieżnością, co przesuwa interpretację z samego kosztu alokacji na zachowanie kolejek i runtime.",
            "writing_use": "Rozdz. 8.7 jako ograniczenie mocnej interpretacji memory-bound.",
            "caveat": "Do jednoznacznego wyjaśnienia przydałyby się dodatkowe metryki GC, alokacji i czasu CPU.",
        },
        {
            "scenario": "Mixed workload - baseline",
            "source_tables": "mixed-baseline",
            "observed_result": relation_summary(
                mixed_baseline,
                "scenario-06-mixed-workload",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("native/JVM platform", "servlet-platform-native", "servlet-platform-jvm"),
                    ("native/JVM virtual", "servlet-virtual-native", "servlet-virtual-jvm"),
                    ("native/JVM reactive", "reactive-native", "reactive-jvm"),
                ],
            ),
            "alignment": "częściowo zgodny",
            "interpretation": "Scenariusz mieszany łączy DB, HTTP i logikę domenową, więc wynik nie izoluje jednego mechanizmu; wyraźna przewaga Native Image w baseline może być związana z krótkim pomiarem i profilem pracy.",
            "writing_use": "Rozdz. 7.3 i 8.8 jako realistyczne, ale mniej diagnostyczne podsumowanie.",
            "caveat": "Nie używać mixed baseline jako samodzielnego dowodu ogólnej przewagi Native Image w usługach długotrwałych.",
        },
        {
            "scenario": "Mixed workload - stress",
            "source_tables": "mixed-stress",
            "observed_result": relation_summary(
                mixed_stress,
                "scenario-06-mixed-workload",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("reactive/platform JVM", "reactive-jvm", "servlet-platform-jvm"),
                    ("VT/platform native", "servlet-virtual-native", "servlet-platform-native"),
                    ("reactive/platform native", "reactive-native", "servlet-platform-native"),
                    ("native/JVM virtual", "servlet-virtual-native", "servlet-virtual-jvm"),
                ],
            ),
            "alignment": "zgodny, ale zależny od metryki",
            "interpretation": "Pod większym obciążeniem VT zwiększa throughput, a reactive-native zachowuje niski RSS, więc wniosek zależy od tego, czy priorytetem jest przepustowość, opóźnienie czy pamięć.",
            "writing_use": "Rozdz. 8.8-8.9 jako tabela kompromisów technologicznych.",
            "caveat": "W scenariuszu mixed raport wskazuje ostrzeżenia dla próbek RSS wariantów native, dlatego RSS należy traktować pomocniczo.",
        },
        {
            "scenario": "Steady-state HTTP/CPU/memory",
            "source_tables": "steady-state, long-run-comparison",
            "observed_result": steady_state_signal(steady),
            "alignment": "potwierdza główne zależności po dłuższej rozgrzewce",
            "interpretation": "Dłuższy pomiar wzmacnia wnioski o HTTP fan-out, neutralności CPU-bound i słabszym throughput Native Image w memory-bound.",
            "writing_use": "Rozdz. 8.3 i 8.10 jako odpowiedź na pytanie o usługi długotrwałe.",
            "caveat": "Reactive-native w HTTP steady-state ma wysoką zmienność throughput, więc nie należy nadmiernie interpretować dokładnej wartości tej relacji.",
        },
    ]


def build_hypothesis_verification_rows(
    canonical_tables: dict[str, list[dict[str, Any]]],
    ratios: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    steady = canonical_tables.get("steady-state", [])
    return [
        {
            "hypothesis": "H1: GraalVM Native Image skraca czas zimnego startu względem JVM/JIT.",
            "verdict": "potwierdzona",
            "evidence": "Ready JVM/native: platform "
            + ratio_value(ratios, "servlet-platform: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + ", virtual "
            + ratio_value(ratios, "servlet-virtual: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + ", reactive "
            + ratio_value(ratios, "reactive: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + ".",
            "scope": "Dotyczy konfiguracji minimalnego startu i pomiaru gotowości aplikacji.",
            "recommended_text": "W badanym środowisku obrazy natywne osiągały gotowość wielokrotnie szybciej niż warianty JVM.",
        },
        {
            "hypothesis": "H2: GraalVM Native Image zmniejsza początkowe zużycie pamięci RSS.",
            "verdict": "potwierdzona",
            "evidence": "RSS JVM/native: platform "
            + ratio_value(ratios, "servlet-platform: JVM RSS / Native RSS", "baseline", "scenario-01-startup")
            + ", virtual "
            + ratio_value(ratios, "servlet-virtual: JVM RSS / Native RSS", "baseline", "scenario-01-startup")
            + ", reactive "
            + ratio_value(ratios, "reactive: JVM RSS / Native RSS", "baseline", "scenario-01-startup")
            + ".",
            "scope": "Najsilniejszy dowód dotyczy RSS po starcie i pierwszym żądaniu, a nie każdej fazy pracy długotrwałej.",
            "recommended_text": "Początkowy footprint RSS był wyraźnie niższy w wariantach Native Image.",
        },
        {
            "hypothesis": "H3: Wątki wirtualne zwiększają skalowalność blokującego I/O przy ograniczonej puli workerów.",
            "verdict": "potwierdzona warunkowo",
            "evidence": "DB thread-scarcity VT/platform: JVM "
            + ratio_value(ratios, "virtual-jvm / platform-jvm throughput", "db-thread-scarcity", "scenario-02-db-io")
            + ", native "
            + ratio_value(ratios, "virtual-native / platform-native throughput", "db-thread-scarcity", "scenario-02-db-io")
            + "; thread-scaling pokazuje zanikanie przewagi po zwiększeniu liczby workerów.",
            "scope": "Hipoteza jest potwierdzona dla konfiguracji z ograniczoną liczbą platformowych workerów.",
            "recommended_text": "Wątki wirtualne poprawiały wynik wtedy, gdy ograniczeniem była liczba workerów zajętych oczekiwaniem.",
        },
        {
            "hypothesis": "H4: Model reaktywny jest konkurencyjny w obciążeniach zdominowanych oczekiwaniem.",
            "verdict": "potwierdzona częściowo",
            "evidence": "Reactive/platform JVM: DB scarcity "
            + ratio_value(ratios, "reactive-jvm / platform-jvm throughput", "db-thread-scarcity", "scenario-02-db-io")
            + ", HTTP stress "
            + ratio_value(ratios, "reactive-jvm / platform-jvm throughput", "stress", "scenario-03-http-fanout")
            + ".",
            "scope": "Wynik jest silniejszy dla HTTP fan-out niż dla DB baseline; zależy od kosztu WebFlux/R2DBC i ścieżki nieblokującej.",
            "recommended_text": "Model reaktywny był korzystny głównie w scenariuszach, w których narzut potoku był mniejszy niż koszt blokującego oczekiwania.",
        },
        {
            "hypothesis": "H5: Modele współbieżności nie przyspieszają pracy CPU-bound.",
            "verdict": "potwierdzona",
            "evidence": "CPU-control VT/platform JVM "
            + ratio_value(ratios, "cpu-control virtual-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound")
            + ", reactive/platform JVM "
            + ratio_value(ratios, "cpu-control reactive-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound")
            + f"; steady-state CPU VT/platform JVM {format_ratio_number(summary_ratio(steady, 'scenario-04-cpu-bound', 'servlet-virtual-jvm', 'servlet-platform-jvm', 'req_s_avg'))}.",
            "scope": "Dotyczy przyjętego endpointu CPU-bound oraz limitu CPU środowiska.",
            "recommended_text": "Wyniki CPU-bound pozostawały blisko 1.0x, co potwierdza, że VT/reactive nie zwiększają dostępnej mocy obliczeniowej.",
        },
        {
            "hypothesis": "H6: Native Image nie gwarantuje wyższego throughputu w usługach długotrwałych.",
            "verdict": "potwierdzona",
            "evidence": "Memory-bound native/JVM throughput: platform "
            + ratio_value(ratios, "servlet-platform: Native / JVM memory-bound throughput", "baseline", "scenario-05-memory-bound")
            + ", virtual "
            + ratio_value(ratios, "servlet-virtual: Native / JVM memory-bound throughput", "baseline", "scenario-05-memory-bound")
            + f"; steady-state memory native/JVM platform {format_ratio_number(summary_ratio(steady, 'scenario-05-memory-bound', 'servlet-platform-native', 'servlet-platform-jvm', 'req_s_avg'))}.",
            "scope": "Najmocniej widoczne w workloadzie pamięciowym i CPU-bound; w mixed/native wyniki są bardziej zależne od metryki.",
            "recommended_text": "Kompilacja AOT poprawiała start i początkowy RSS, lecz nie dawała jednolitej przewagi throughputu w pracy ustalonej.",
        },
        {
            "hypothesis": "H7: Skuteczność VT/reactive zależy od dominującego zasobu.",
            "verdict": "potwierdzona",
            "evidence": "HTTP stress i DB scarcity pokazują przewagi VT/reactive, CPU-control pozostaje blisko 1.0x, a db-pool-scaling pokazuje zanik przewagi po zmianie wąskiego gardła.",
            "scope": "Dotyczy porównywanych klas obciążeń: I/O-bound, network-bound, CPU-bound, memory-bound i mixed.",
            "recommended_text": "Wyniki należy interpretować przez pryzmat dominującego zasobu, a nie samej technologii.",
        },
    ]


def build_chapter_map_rows() -> list[dict[str, Any]]:
    return [
        {
            "chapter_section": "7.1 Charakterystyka finalnego zestawu pomiarów",
            "use": "Opisać liczbę przebiegów, warianty, kampanie kontrolne, steady-state i ostrzeżenia jakościowe.",
            "primary_tables": "runs.csv, campaign-config.csv, quality-notes.csv",
            "primary_figures": "brak obowiązkowego wykresu",
            "writing_note": "Zaznaczyć, że raport łączy kampanie bazowe, kontrolne i dłuższe steady-state.",
        },
        {
            "chapter_section": "7.2 Zimny start i początkowy narzut pamięciowy",
            "use": "Przedstawić ready time, first request oraz RSS po starcie.",
            "primary_tables": "startup-summary.csv, startup-control.csv, ratios.csv",
            "primary_figures": "startup-ready.svg, startup-rss.svg",
            "writing_note": "Użyć median; ostrzeżenia CV przenieść do 7.10 lub 8.10.",
        },
        {
            "chapter_section": "7.3 Seria bazowa",
            "use": "Pokazać DB, HTTP, CPU, memory i mixed przy umiarkowanym obciążeniu.",
            "primary_tables": "db-baseline.csv, http-fanout-baseline.csv, cpu-baseline.csv, memory-bound.csv, mixed-baseline.csv",
            "primary_figures": "wybrane wykresy throughput/p95, nie wszystkie naraz",
            "writing_note": "Nie wyciągać jeszcze ostatecznych wniosków; baseline jest punktem odniesienia.",
        },
        {
            "chapter_section": "7.4 Seria wysokiego obciążenia",
            "use": "Pokazać HTTP stress i mixed stress oraz zmianę baseline vs stress.",
            "primary_tables": "http-fanout-stress.csv, mixed-stress.csv, baseline-vs-stress.csv",
            "primary_figures": "http-fanout-stress-throughput.svg, http-fanout-stress-p95.svg",
            "writing_note": "HTTP stress jest jednym z najmocniejszych wyników dla VT/reactive.",
        },
        {
            "chapter_section": "7.5 Kontrola ograniczonej współbieżności DB",
            "use": "Przedstawić scarcity, thread-scaling i pool-scaling jako zestaw wyjaśniający mechanizm.",
            "primary_tables": "db-thread-scarcity.csv, db-thread-scaling.csv, db-pool-scaling.csv, mechanism-notes.csv",
            "primary_figures": "db-thread-scarcity-throughput.svg, db-thread-scarcity-p95.svg",
            "writing_note": "To najważniejsze miejsce do warunkowej interpretacji zalet VT w DB I/O.",
        },
        {
            "chapter_section": "7.6 Kontrola CPU",
            "use": "Pokazać neutralność modeli współbieżności i niższy throughput Native Image.",
            "primary_tables": "cpu-control.csv, jmh-summary.csv, steady-state.csv",
            "primary_figures": "cpu-control-throughput.svg, steady-state-cpu-throughput.svg",
            "writing_note": "CPU-bound pełni rolę kontroli negatywnej dla VT/reactive.",
        },
        {
            "chapter_section": "7.7 JVM/JIT vs GraalVM Native Image",
            "use": "Zestawić startup, RSS oraz throughput w CPU/memory/mixed.",
            "primary_tables": "thesis-summary.csv, scenario-interpretation.csv, steady-state-ratios.csv",
            "primary_figures": "ratio-native-startup-i-rss.svg, memory-bound-throughput.svg",
            "writing_note": "Oddzielić start od pracy ustalonej; to najważniejsze rozróżnienie dla Native Image.",
        },
        {
            "chapter_section": "7.8 Platform threads, virtual threads i reactive",
            "use": "Porównać modele współbieżności w DB, HTTP, CPU, memory i mixed.",
            "primary_tables": "tradeoff-summary.csv, long-run-comparison.csv, safe-claims.csv",
            "primary_figures": "ratio-virtual-reactive-vs-platform-dla-i-o.svg",
            "writing_note": "Nie pisać o uniwersalnej przewadze VT/reactive; opisać warunki, w których przewaga się ujawnia.",
        },
        {
            "chapter_section": "7.9 Przepustowość, opóźnienia i RSS",
            "use": "Omówić przypadki, w których najlepszy throughput, p95 i RSS wskazują różne warianty.",
            "primary_tables": "tradeoff-summary.csv, recommended-figures.csv",
            "primary_figures": "scatter-*.svg, steady-state-memory-rss.svg",
            "writing_note": "To miejsce na pojęcie efektywności, a nie tylko wydajności.",
        },
        {
            "chapter_section": "7.10 Stabilność wyników",
            "use": "Zebrać CV, warningi, brak błędów krytycznych i ograniczenia RSS/pinning.",
            "primary_tables": "quality-checks.csv, quality-notes.csv, limitations.csv",
            "primary_figures": "*-repeats.svg",
            "writing_note": "Ostrzeżenia nie przekreślają runa, ale zawężają siłę niektórych wniosków.",
        },
        {
            "chapter_section": "8 Dyskusja i 9 Podsumowanie",
            "use": "Odpowiedzieć na hipotezy i pytania badawcze.",
            "primary_tables": "hypothesis-verification.csv, draft-paragraphs.csv, safe-claims.csv",
            "primary_figures": "wybrane wykresy ratio",
            "writing_note": "Dyskusja powinna mówić o mechanizmach, ograniczeniach i kompromisach, a nie powtarzać tabel.",
        },
    ]


def build_tradeoff_summary_rows(canonical_tables: dict[str, list[dict[str, Any]]]) -> list[dict[str, Any]]:
    result = []
    for table_name in [
        "startup-summary",
        "db-baseline",
        "db-thread-scarcity",
        "http-fanout-baseline",
        "http-fanout-stress",
        "cpu-control",
        "memory-bound",
        "mixed-baseline",
        "mixed-stress",
    ]:
        rows = canonical_tables.get(table_name, [])
        if not rows:
            continue
        scenario = rows[0].get("scenario", "")
        if scenario == "scenario-01-startup":
            ready = best_metric_text(rows, scenario, "ready_ms_median", "ms", lower_is_better=True)
            rss = best_metric_text(rows, scenario, "startup_rss_mb_median", "MB", lower_is_better=True)
            result.append(
                {
                    "source_table": table_name,
                    "scenario": scenario,
                    "best_throughput_or_ready": ready,
                    "best_p95": "n/a",
                    "lowest_rss": rss,
                    "metric_alignment": "spójny kierunek Native Image",
                    "interpretation": "W startup kluczowe metryki faworyzują obrazy natywne, choć należy uwzględnić zmienność pierwszych powtórzeń.",
                }
            )
            continue
        best_throughput = best_metric_text(rows, scenario, "req_s_avg", "req/s")
        best_p95 = best_metric_text(rows, scenario, "latency_p95_ms_avg", "ms", lower_is_better=True)
        lowest_rss = best_metric_text(rows, scenario, "rss_avg_mb_avg", "MB", lower_is_better=True)
        result.append(
            {
                "source_table": table_name,
                "scenario": scenario,
                "best_throughput_or_ready": best_throughput,
                "best_p95": best_p95,
                "lowest_rss": lowest_rss,
                "metric_alignment": metric_alignment(best_throughput, best_p95, lowest_rss),
                "interpretation": tradeoff_interpretation(table_name, best_throughput, best_p95, lowest_rss),
            }
        )

    for scenario in ["scenario-03-http-fanout", "scenario-04-cpu-bound", "scenario-05-memory-bound"]:
        rows = [row for row in canonical_tables.get("steady-state", []) if row.get("scenario") == scenario]
        if not rows:
            continue
        best_throughput = best_metric_text(rows, scenario, "req_s_avg", "req/s")
        best_p95 = best_metric_text(rows, scenario, "latency_p95_ms_avg", "ms", lower_is_better=True)
        lowest_rss = best_metric_text(rows, scenario, "rss_avg_mb_avg", "MB", lower_is_better=True)
        result.append(
            {
                "source_table": f"steady-state:{scenario}",
                "scenario": scenario,
                "best_throughput_or_ready": best_throughput,
                "best_p95": best_p95,
                "lowest_rss": lowest_rss,
                "metric_alignment": metric_alignment(best_throughput, best_p95, lowest_rss),
                "interpretation": "Dłuższy pomiar służy do weryfikacji, czy relacje z krótszych kampanii utrzymują się po rozgrzewce.",
            }
        )
    return result


def build_long_run_comparison_rows(canonical_tables: dict[str, list[dict[str, Any]]]) -> list[dict[str, Any]]:
    comparisons = [
        (
            "HTTP fan-out",
            "http-scaling",
            "scenario-03-http-fanout",
            {"vus": "25"},
            "steady-state",
            "scenario-03-http-fanout",
            {"vus": "25"},
        ),
        (
            "CPU-bound",
            "cpu-control",
            "scenario-04-cpu-bound",
            {},
            "steady-state",
            "scenario-04-cpu-bound",
            {"vus": "1"},
        ),
        (
            "Memory-bound",
            "memory-control",
            "scenario-05-memory-bound",
            {"vus": "5"},
            "steady-state",
            "scenario-05-memory-bound",
            {"vus": "5"},
        ),
    ]
    result = []
    for label, short_table, short_scenario, short_filters, long_table, long_scenario, long_filters in comparisons:
        short_rows = filtered_rows(canonical_tables.get(short_table, []), short_scenario, short_filters)
        long_rows = filtered_rows(canonical_tables.get(long_table, []), long_scenario, long_filters)
        for variant in sorted({row.get("variant") for row in short_rows} & {row.get("variant") for row in long_rows}, key=variant_sort_key):
            short_row = row_for(short_rows, short_scenario, str(variant))
            long_row = row_for(long_rows, long_scenario, str(variant))
            if not short_row or not long_row:
                continue
            ratio = safe_ratio(long_row.get("req_s_avg"), short_row.get("req_s_avg"))
            result.append(
                {
                    "scenario": label,
                    "variant": variant,
                    "short_source": comparable_source(short_table, short_filters),
                    "steady_source": comparable_source(long_table, long_filters),
                    "short_req_s": short_row.get("req_s_avg"),
                    "steady_req_s": long_row.get("req_s_avg"),
                    "steady_over_short": format_ratio_number(ratio),
                    "short_p95_ms": short_row.get("latency_p95_ms_avg"),
                    "steady_p95_ms": long_row.get("latency_p95_ms_avg"),
                    "interpretation": long_run_interpretation(label, str(variant), ratio),
                }
            )
    return result


def build_safe_claim_rows(
    canonical_tables: dict[str, list[dict[str, Any]]],
    ratios: list[dict[str, Any]],
    steady_state_ratios: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    return [
        {
            "topic": "Native Image i startup",
            "evidence": "Ready speedup "
            + ratio_value(ratios, "servlet-platform: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + "-"
            + ratio_value(ratios, "reactive: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + "; RSS reduction "
            + ratio_value(ratios, "servlet-platform: JVM RSS / Native RSS", "baseline", "scenario-01-startup")
            + "-"
            + ratio_value(ratios, "reactive: JVM RSS / Native RSS", "baseline", "scenario-01-startup")
            + ".",
            "safe_claim": "W badanej konfiguracji Native Image wyraźnie skracał czas gotowości i zmniejszał początkowy RSS.",
            "avoid_claim": "Native Image zawsze jest szybszy i zużywa mniej pamięci.",
            "why": "Dane dotyczą startupu; throughput usług długotrwałych jest zależny od workloadu.",
        },
        {
            "topic": "VT w DB I/O",
            "evidence": "DB scarcity VT/platform JVM "
            + ratio_value(ratios, "virtual-jvm / platform-jvm throughput", "db-thread-scarcity", "scenario-02-db-io")
            + "; db-thread-scaling "
            + ratio_series(canonical_tables.get("db-thread-scaling", []), "platform_tomcat_threads", "servlet-virtual-jvm", "servlet-platform-jvm")
            + ".",
            "safe_claim": "Wątki wirtualne pomagały w DB I/O wtedy, gdy ograniczeniem była liczba platformowych workerów.",
            "avoid_claim": "Wątki wirtualne zawsze przyspieszają operacje bazodanowe.",
            "why": "Po zwiększeniu workerów lub przy ograniczeniu puli DB przewaga zanikała.",
        },
        {
            "topic": "Reactive w I/O",
            "evidence": "Reactive/platform JVM: DB scarcity "
            + ratio_value(ratios, "reactive-jvm / platform-jvm throughput", "db-thread-scarcity", "scenario-02-db-io")
            + ", HTTP stress "
            + ratio_value(ratios, "reactive-jvm / platform-jvm throughput", "stress", "scenario-03-http-fanout")
            + ".",
            "safe_claim": "Model reaktywny był konkurencyjny w wybranych scenariuszach oczekiwania, szczególnie HTTP fan-out.",
            "avoid_claim": "Reactive jest zawsze lepszy od servlet/VT.",
            "why": "W DB baseline reactive był wolniejszy od wariantów servletowych.",
        },
        {
            "topic": "HTTP fan-out",
            "evidence": "HTTP stress VT/platform JVM "
            + ratio_value(ratios, "virtual-jvm / platform-jvm throughput", "stress", "scenario-03-http-fanout")
            + ", reactive/platform JVM "
            + ratio_value(ratios, "reactive-jvm / platform-jvm throughput", "stress", "scenario-03-http-fanout")
            + "; steady-state ratios include "
            + steady_ratio_lookup(steady_state_ratios, "scenario-03-http-fanout", "reactive/platform JVM")
            + ".",
            "safe_claim": "HTTP fan-out był najczytelniejszym scenariuszem przewagi VT i reactive nad platform threads.",
            "avoid_claim": "HTTP zawsze będzie szybszy na reactive albo VT.",
            "why": "Wniosek zależy od kontrolowanego opóźnienia upstream i liczby równoległych operacji oczekujących.",
        },
        {
            "topic": "CPU-bound",
            "evidence": "CPU-control VT/platform JVM "
            + ratio_value(ratios, "cpu-control virtual-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound")
            + ", reactive/platform JVM "
            + ratio_value(ratios, "cpu-control reactive-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound")
            + ".",
            "safe_claim": "W scenariuszu CPU-bound model współbieżności nie zmieniał istotnie przepustowości.",
            "avoid_claim": "VT lub reactive przyspieszają obliczenia CPU.",
            "why": "Liczba wątków nie zwiększa limitu CPU dostępnego dla procesu.",
        },
        {
            "topic": "Memory-bound",
            "evidence": "Native/JVM memory-bound platform "
            + ratio_value(ratios, "servlet-platform: Native / JVM memory-bound throughput", "baseline", "scenario-05-memory-bound")
            + "; steady-state "
            + steady_ratio_lookup(steady_state_ratios, "scenario-05-memory-bound", "native/JVM platform")
            + ".",
            "safe_claim": "W workloadzie pamięciowym JVM/JIT uzyskał wyższy throughput niż Native Image.",
            "avoid_claim": "Native Image ma zawsze mniejsze koszty pamięciowe w pracy ustalonej.",
            "why": "Początkowy RSS i throughput alokacyjny mierzą inne aspekty efektywności.",
        },
        {
            "topic": "Mixed workload",
            "evidence": relation_summary(
                canonical_tables.get("mixed-stress", []),
                "scenario-06-mixed-workload",
                [
                    ("VT/platform JVM", "servlet-virtual-jvm", "servlet-platform-jvm"),
                    ("VT/platform native", "servlet-virtual-native", "servlet-platform-native"),
                ],
            ),
            "safe_claim": "Scenariusz mieszany pokazuje kompromisy między throughput, opóźnieniami i RSS, a nie pojedynczą przewagę technologii.",
            "avoid_claim": "Mixed workload jednoznacznie dowodzi przewagi jednego wariantu.",
            "why": "Scenariusz łączy kilka mechanizmów i w części metryk wskazuje różne warianty.",
        },
        {
            "topic": "Pinning",
            "evidence": "Pinning summary should be treated as an additional experiment, not a main throughput benchmark.",
            "safe_claim": "Eksperyment pinning można opisać jako dodatkową kontrolę ryzyka VT, z ostrożnym zakresem wnioskowania.",
            "avoid_claim": "Kampania pinning ilościowo potwierdza skalę przypinania w całym systemie.",
            "why": "Siła wniosku zależy od poprawnych zdarzeń JFR i reprezentatywności ścieżki synchronizacji.",
        },
    ]


def build_limitations_rows(quality_notes: list[dict[str, Any]]) -> list[dict[str, Any]]:
    rows = [
        {
            "area": "Zakres środowiska",
            "evidence": "Kampania pochodzi z jednego kontrolowanego środowiska pomiarowego.",
            "effect": "Wyników nie należy automatycznie przenosić na inne konfiguracje CPU, pamięci, bazy danych lub sieci.",
            "recommended_wording": "Wnioski odnoszą się do przyjętego środowiska, limitów zasobów i implementacji eksperymentalnej.",
        },
        {
            "area": "Liczba powtórzeń",
            "evidence": "Większość mierzonych serii ma trzy powtórzenia na wariant; startup-control ma pięć powtórzeń.",
            "effect": "Wyniki są wystarczające do analizy porównawczej, ale nie zastępują pełnej analizy statystycznej wielu niezależnych dni pomiarowych.",
            "recommended_wording": "Interpretację oparto na średnich, medianach, CV oraz kontrolach mechanizmu.",
        },
        {
            "area": "Porównanie reactive i servlet",
            "evidence": "Reactive używa WebFlux/R2DBC, a servlet używa Spring MVC/JDBC.",
            "effect": "Porównanie obejmuje konkretną implementację stosów, nie abstrakcyjny model pozbawiony narzutu bibliotek.",
            "recommended_wording": "Wariant reaktywny należy interpretować jako implementację WebFlux/R2DBC w tym systemie.",
        },
        {
            "area": "RSS w scenariuszu mixed",
            "evidence": "Quality notes wskazują małą liczbę próbek RSS dla szybkich przebiegów native mixed.",
            "effect": "RSS mixed powinien być metryką pomocniczą, nie głównym dowodem footprintu.",
            "recommended_wording": "Dla footprintu główny nacisk położono na startup RSS i steady-state RSS.",
        },
        {
            "area": "Memory-bound",
            "evidence": "Memory-control pokazuje brak przewagi VT przy VUS=1 i przewagę przy większej współbieżności.",
            "effect": "Przyczyny przewagi VT nie można przypisać bezpośrednio samej pracy pamięciowej.",
            "recommended_wording": "Wynik memory-bound wymaga interpretacji przez kolejki, planowanie i potencjalne efekty GC.",
        },
    ]
    for note in quality_notes:
        rows.append(
            {
                "area": note.get("area"),
                "evidence": note.get("finding"),
                "effect": note.get("consequence"),
                "recommended_wording": "Uwzględnić jako zastrzeżenie przy interpretacji odpowiadającej sekcji wyników.",
            }
        )
    return rows


def build_draft_paragraph_rows(
    canonical_tables: dict[str, list[dict[str, Any]]],
    ratios: list[dict[str, Any]],
    steady_state_ratios: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    return [
        {
            "section": "7.2 Zimny start",
            "purpose": "gotowy akapit wynikowy",
            "draft_text": "W scenariuszu zimnego startu warianty GraalVM Native Image osiągały gotowość znacznie szybciej niż odpowiadające im warianty JVM/JIT. Stosunek mediany czasu gotowości JVM do Native Image wynosił odpowiednio "
            + ratio_value(ratios, "servlet-platform: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + " dla wariantu z wątkami platformowymi, "
            + ratio_value(ratios, "servlet-virtual: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + " dla wariantu z wątkami wirtualnymi oraz "
            + ratio_value(ratios, "reactive: JVM ready / Native ready", "baseline", "scenario-01-startup")
            + " dla wariantu reaktywnego. Wynik ten jest spójny z oczekiwanym efektem kompilacji AOT, ponieważ w fazie uruchomienia ograniczony zostaje koszt ładowania klas, startu JVM i początkowej kompilacji kodu.",
        },
        {
            "section": "7.5 DB I/O",
            "purpose": "akapit łączący scarcity i kontrole",
            "draft_text": "Najbardziej jednoznaczny efekt wątków wirtualnych w scenariuszu dostępu do bazy danych wystąpił w serii ograniczonej współbieżności. W tej konfiguracji przepustowość wariantu virtual była względem platform wyższa o "
            + ratio_value(ratios, "virtual-jvm / platform-jvm throughput", "db-thread-scarcity", "scenario-02-db-io")
            + " na JVM oraz "
            + ratio_value(ratios, "virtual-native / platform-native throughput", "db-thread-scarcity", "scenario-02-db-io")
            + " w Native Image. Kontrola skalowania workerów wskazuje jednak, że przewaga ta była zależna od ograniczenia liczby wątków platformowych: "
            + ratio_series(canonical_tables.get("db-thread-scaling", []), "platform_tomcat_threads", "servlet-virtual-jvm", "servlet-platform-jvm")
            + ".",
        },
        {
            "section": "7.4 HTTP fan-out",
            "purpose": "akapit wynikowy dla network-bound",
            "draft_text": "Scenariusz HTTP fan-out pod wysokim obciążeniem najczytelniej pokazał korzyści modeli umożliwiających obsługę wielu operacji oczekujących. Wariant virtual na JVM uzyskał "
            + ratio_value(ratios, "virtual-jvm / platform-jvm throughput", "stress", "scenario-03-http-fanout")
            + " przepustowości wariantu platformowego, a wariant reaktywny "
            + ratio_value(ratios, "reactive-jvm / platform-jvm throughput", "stress", "scenario-03-http-fanout")
            + ". W pomiarze steady-state relacje te pozostały wysokie: "
            + steady_ratio_lookup(steady_state_ratios, "scenario-03-http-fanout", "virtual/platform JVM")
            + " dla virtual/platform JVM oraz "
            + steady_ratio_lookup(steady_state_ratios, "scenario-03-http-fanout", "reactive/platform JVM")
            + " dla reactive/platform JVM.",
        },
        {
            "section": "7.6 CPU-bound",
            "purpose": "akapit kontroli negatywnej",
            "draft_text": "W scenariuszu CPU-bound różnice między modelami współbieżności były pomijalne. W serii kontrolnej stosunek przepustowości virtual/platform na JVM wyniósł "
            + ratio_value(ratios, "cpu-control virtual-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound")
            + ", a reactive/platform "
            + ratio_value(ratios, "cpu-control reactive-jvm / platform-jvm throughput", "cpu-control", "scenario-04-cpu-bound")
            + ". Oznacza to, że w badanym obciążeniu liczba i typ wątków nie zwiększały dostępnej mocy obliczeniowej CPU.",
        },
        {
            "section": "7.9 Memory-bound",
            "purpose": "akapit ostrożnej interpretacji",
            "draft_text": "Scenariusz memory-bound wymaga ostrożnej interpretacji, ponieważ łączy koszt alokacji, przetwarzania struktur danych oraz zachowanie runtime. Warianty JVM/JIT uzyskały wyższą przepustowość niż odpowiadające im warianty Native Image; relacja native/JVM dla wariantu platform wyniosła "
            + ratio_value(ratios, "servlet-platform: Native / JVM memory-bound throughput", "baseline", "scenario-05-memory-bound")
            + ", a w steady-state "
            + steady_ratio_lookup(steady_state_ratios, "scenario-05-memory-bound", "native/JVM platform")
            + ". Jednocześnie przewaga VT nad platform pojawiała się dopiero przy współbieżności, dlatego nie należy interpretować jej jako bezpośredniego przyspieszenia pracy pamięciowej.",
        },
        {
            "section": "8.3 Native Image w usługach długotrwałych",
            "purpose": "akapit dyskusji",
            "draft_text": "Wyniki wskazują, że korzyści GraalVM Native Image były najbardziej jednoznaczne w fazie startu aplikacji i początkowego zużycia RSS. W pracy ustalonej wpływ kompilacji AOT zależał od charakteru obciążenia: w scenariuszach CPU-bound i memory-bound warianty JVM/JIT uzyskiwały wyższą przepustowość, podczas gdy w scenariuszu mixed część wariantów natywnych pozostawała konkurencyjna. Wniosek ten przemawia za rozdzieleniem analizy krótkotrwałego uruchomienia od analizy usług długotrwałych.",
        },
        {
            "section": "8.4-8.5 Modele współbieżności",
            "purpose": "akapit dyskusji",
            "draft_text": "Wątki wirtualne i model reaktywny były najkorzystniejsze w scenariuszach zdominowanych oczekiwaniem, szczególnie wtedy, gdy klasyczny model blokujący wiązał ograniczoną pulę workerów przez czas oczekiwania na DB lub upstream HTTP. Wyniki kontroli DB pokazują jednak, że przewaga zanikała po zmianie wąskiego gardła na pulę połączeń lub po zwiększeniu liczby workerów platformowych. Oznacza to, że przewaga modeli współbieżności nie jest cechą uniwersalną, lecz zależy od dominującego zasobu.",
        },
        {
            "section": "8.10 Ograniczenia",
            "purpose": "akapit trafności wyników",
            "draft_text": "Interpretacja wyników wymaga uwzględnienia ograniczeń kampanii. Raport jakości wskazuje ostrzeżenia dotyczące zmienności startup wariantów Native Image, małej liczby próbek RSS w szybkich przebiegach mixed-native oraz wysokiej zmienności throughput reactive-native w HTTP steady-state. Ostrzeżenia te nie unieważniają głównych wniosków, ale zawężają zakres interpretacji wybranych metryk i uzasadniają ostrożne formułowanie twierdzeń.",
        },
    ]


def row_for(rows: list[dict[str, Any]], scenario: str, variant: str) -> dict[str, Any] | None:
    for row in rows:
        if row.get("scenario") == scenario and row.get("variant") == variant:
            return row
    return None


def filtered_rows(rows: list[dict[str, Any]], scenario: str, filters: dict[str, Any]) -> list[dict[str, Any]]:
    result = []
    for row in rows:
        if row.get("scenario") != scenario:
            continue
        if all(str(row.get(key)) == str(value) for key, value in filters.items()):
            result.append(row)
    return result


def relation_summary(
    rows: list[dict[str, Any]],
    scenario: str,
    pairs: list[tuple[str, str, str]],
    metric: str = "req_s_avg",
) -> str:
    parts = []
    for label, numerator, denominator in pairs:
        parts.append(f"{label}={format_ratio_number(summary_ratio(rows, scenario, numerator, denominator, metric))}")
    return ", ".join(parts) if parts else "n/a"


def best_metric_row(
    rows: list[dict[str, Any]],
    scenario: str,
    metric: str,
    lower_is_better: bool = False,
) -> dict[str, Any] | None:
    candidates = [
        row for row in rows
        if row.get("scenario") == scenario and to_float(row.get(metric)) is not None
    ]
    if not candidates:
        return None
    return sorted(
        candidates,
        key=lambda row: to_float(row.get(metric)) or 0,
        reverse=not lower_is_better,
    )[0]


def best_metric_text(
    rows: list[dict[str, Any]],
    scenario: str,
    metric: str,
    unit: str,
    lower_is_better: bool = False,
) -> str:
    row = best_metric_row(rows, scenario, metric, lower_is_better=lower_is_better)
    if not row:
        return "n/a"
    return f"{row.get('variant')} {format_metric(row.get(metric), unit)}"


def format_metric(value: Any, unit: str = "") -> str:
    text = format_number(value)
    if not text:
        return "n/a"
    return f"{text} {unit}".strip()


def extract_variant_from_best_text(value: str) -> str:
    if not value or value == "n/a":
        return ""
    return value.split(" ", 1)[0]


def metric_alignment(best_throughput: str, best_p95: str, lowest_rss: str) -> str:
    variants = {
        extract_variant_from_best_text(best_throughput),
        extract_variant_from_best_text(best_p95),
        extract_variant_from_best_text(lowest_rss),
    }
    variants.discard("")
    if len(variants) <= 1:
        return "spójne metryki"
    return "kompromis metryk"


def tradeoff_interpretation(table_name: str, best_throughput: str, best_p95: str, lowest_rss: str) -> str:
    alignment = metric_alignment(best_throughput, best_p95, lowest_rss)
    if alignment == "spójne metryki":
        return "Ten sam wariant wypada najlepiej w głównych metrykach, więc interpretacja jest relatywnie prosta."
    if "http-fanout-stress" in table_name:
        return "Throughput i p95 wspierają wniosek o przewadze VT/reactive, ale RSS może wskazywać inny wariant, szczególnie w Native Image."
    if "memory" in table_name:
        return "Wynik należy omawiać jako kompromis między przepustowością, opóźnieniami i RSS, a nie jako pojedynczy ranking technologii."
    if "mixed" in table_name:
        return "Scenariusz miesza mechanizmy, dlatego różne metryki mogą wskazywać różne warianty."
    return "Najlepszy wariant zależy od metryki, co wymaga osobnego omówienia wydajności i efektywności."


def stress_shift_summary(baseline_stress: list[dict[str, Any]], scenario: str) -> str:
    rows = [row for row in baseline_stress if row.get("scenario") == scenario]
    if not rows:
        return "n/a"
    parts = []
    for variant in ["servlet-platform-jvm", "servlet-virtual-jvm", "reactive-jvm", "servlet-platform-native", "servlet-virtual-native", "reactive-native"]:
        for row in rows:
            if row.get("variant") == variant:
                parts.append(
                    f"{variant} stress/baseline req/s={format_ratio_number(to_float(row.get('stress / baseline req/s')))}, p95={format_ratio_number(to_float(row.get('stress / baseline p95')))}"
                )
                break
    return "; ".join(parts) if parts else "n/a"


def comparable_source(table_name: str, filters: dict[str, Any]) -> str:
    if not filters:
        return table_name
    return table_name + " (" + ", ".join(f"{key}={value}" for key, value in filters.items()) + ")"


def long_run_interpretation(label: str, variant: str, ratio: float | None) -> str:
    if ratio is None:
        return "Brak pełnego porównania krótkiej i długiej serii."
    if label == "HTTP fan-out":
        if ratio > 1.5:
            return "Po dłuższej rozgrzewce wariant osiąga wyższą przepustowość niż w krótkiej serii kontrolnej."
        if 0.9 <= ratio <= 1.1:
            return "Dłuższy pomiar potwierdza stabilność relacji z krótkiej serii."
        return "Dłuższy pomiar zmienia poziom throughput, co warto omówić przy interpretacji steady-state."
    if label == "CPU-bound":
        if 0.95 <= ratio <= 1.05:
            return "Dłuższy pomiar potwierdza stabilną kontrolę CPU-bound."
        return "Dłuższy pomiar zmienia throughput CPU-bound; należy sprawdzić wpływ rozgrzewki lub limitów CPU."
    if label == "Memory-bound":
        if ratio > 1.1:
            return "Dłuższa rozgrzewka poprawia wynik względem krótkiej serii, ale relacje między wariantami nadal wymagają interpretacji workloadu alokacyjnego."
        if 0.9 <= ratio <= 1.1:
            return "Dłuższy pomiar potwierdza poziom z krótkiej serii dla tego wariantu."
        return "Dłuższy pomiar obniża throughput względem krótkiej serii; interpretować razem z RSS i CPU."
    return "Porównanie short/steady pomaga ocenić wpływ rozgrzewki i długości pomiaru."


def steady_ratio_lookup(rows: list[dict[str, Any]], scenario: str, relation: str) -> str:
    for row in rows:
        if row.get("scenario") == scenario and row.get("relation") == relation:
            return str(row.get("value") or "n/a")
    return "n/a"


def build_campaign_config_rows(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    grouped: dict[tuple[str, bool, str, str], list[dict[str, Any]]] = defaultdict(list)
    for row in rows:
        grouped[(row["campaign_kind"], row["calibration"], row["campaign_id"], row["scenario"])].append(row)

    config_rows = []
    for (campaign_kind, calibration, campaign_id, scenario), group in sorted(grouped.items()):
        if calibration:
            continue
        env = merge_generator_env(group)
        config_rows.append(
            {
                "campaign_kind": campaign_kind,
                "campaign_id": campaign_id,
                "scenario": scenario,
                "variants": len({row["variant"] for row in group}),
                "repeats_per_variant": repeats_descriptor(group),
                "vus": first_non_empty(row.get("generator_vus") for row in group),
                "duration": first_non_empty(row.get("generator_duration") for row in group),
                "iterations": first_non_empty(row.get("generator_iterations") for row in group),
                "mode": first_non_empty(row.get("generator_mode") for row in group),
                "warmup": first_non_empty(row.get("generator_warmup") for row in group),
                "warmup_vus": first_non_empty(row.get("generator_warmup_vus") for row in group),
                "warmup_iterations": first_non_empty(row.get("generator_warmup_iterations") for row in group),
                "delay_ms": env.get("DELAY_MS"),
                "pricing_delay_ms": env.get("PRICING_DELAY_MS"),
                "inventory_delay_ms": env.get("INVENTORY_DELAY_MS"),
                "shipping_delay_ms": env.get("SHIPPING_DELAY_MS"),
                "timeout_ms": env.get("TIMEOUT_MS"),
                "records": env.get("RECORDS"),
                "top_n": env.get("TOP_N"),
                "db_pool": first_non_empty(
                    row.get("jdbc_pool_max_size") or row.get("r2dbc_pool_max_size") for row in group
                ),
                "platform_tomcat_threads": first_non_empty(
                    row.get("tomcat_worker_threads") for row in group if row["variant"].startswith("servlet-platform")
                ),
                "image_tags": ";".join(sorted({str(row["image_tag"]) for row in group if row.get("image_tag")})),
                "commits": ";".join(sorted({short_sha(str(row["commit"])) for row in group if row.get("commit")})),
            }
        )
    return config_rows


def build_control_matrix_rows(
    summary: list[dict[str, Any]],
    campaign_config: list[dict[str, Any]],
    campaign_kind: str,
) -> list[dict[str, Any]]:
    config_by_key = {
        (row["campaign_kind"], row["campaign_id"], row["scenario"]): row
        for row in campaign_config
    }
    rows = []
    for row in summary:
        if row["calibration"] or row["campaign_kind"] != campaign_kind:
            continue
        config = config_by_key.get((row["campaign_kind"], row["campaign_id"], row["scenario"]), {})
        rows.append(
            {
                "campaign_kind": row["campaign_kind"],
                "campaign_id": row["campaign_id"],
                "scenario": row["scenario"],
                "variant": row["variant"],
                "repeats": row["repeats"],
                "vus": config.get("vus"),
                "duration": config.get("duration"),
                "warmup": config.get("warmup"),
                "warmup_vus": config.get("warmup_vus"),
                "delay_ms": config.get("delay_ms"),
                "timeout_ms": config.get("timeout_ms"),
                "records": config.get("records"),
                "top_n": config.get("top_n"),
                "db_pool": config.get("db_pool"),
                "platform_tomcat_threads": config.get("platform_tomcat_threads"),
                "ready_ms_avg": row.get("ready_ms_avg"),
                "ready_ms_median": row.get("ready_ms_median"),
                "startup_rss_mb_avg": row.get("startup_rss_mb_avg"),
                "startup_rss_mb_median": row.get("startup_rss_mb_median"),
                "req_s_avg": row.get("req_s_avg"),
                "latency_avg_ms_avg": row.get("latency_avg_ms_avg"),
                "latency_p95_ms_avg": row.get("latency_p95_ms_avg"),
                "fail_rate_pct_avg": row.get("fail_rate_pct_avg"),
                "checks_pass_pct_avg": row.get("checks_pass_pct_avg"),
                "rss_avg_mb_avg": row.get("rss_avg_mb_avg"),
                "rss_p95_mb_avg": row.get("rss_p95_mb_avg"),
                "cpu_avg_pct_avg": row.get("cpu_avg_pct_avg"),
                "cpu_p95_pct_avg": row.get("cpu_p95_pct_avg"),
                "req_s_cv_pct": row.get("req_s_cv_pct"),
                "latency_p95_ms_cv_pct": row.get("latency_p95_ms_cv_pct"),
                "ready_ms_cv_pct": row.get("ready_ms_cv_pct"),
                "startup_rss_mb_cv_pct": row.get("startup_rss_mb_cv_pct"),
            }
        )
    return sorted(
        rows,
        key=lambda row: (
            str(row.get("campaign_id")),
            str(row.get("scenario")),
            variant_sort_key(str(row.get("variant"))),
        ),
    )


def build_baseline_stress_rows(summary: list[dict[str, Any]]) -> list[dict[str, Any]]:
    by_key = {
        (row["campaign_kind"], row["scenario"], row["variant"]): row
        for row in summary
        if not row["calibration"]
    }
    rows = []
    for scenario in ["scenario-02-db-io", "scenario-03-http-fanout", "scenario-06-mixed-workload"]:
        for variant in VARIANT_ORDER:
            baseline = by_key.get(("baseline", scenario, variant))
            stress = by_key.get(("stress", scenario, variant))
            if not baseline or not stress:
                continue
            rows.append(
                {
                    "scenario": scenario,
                    "variant": variant,
                    "baseline req/s": baseline.get("req_s_avg"),
                    "stress req/s": stress.get("req_s_avg"),
                    "stress / baseline req/s": safe_ratio(stress.get("req_s_avg"), baseline.get("req_s_avg")),
                    "baseline p95 ms": baseline.get("latency_p95_ms_avg"),
                    "stress p95 ms": stress.get("latency_p95_ms_avg"),
                    "stress / baseline p95": safe_ratio(stress.get("latency_p95_ms_avg"), baseline.get("latency_p95_ms_avg")),
                    "baseline rss MB": baseline.get("rss_avg_mb_avg"),
                    "stress rss MB": stress.get("rss_avg_mb_avg"),
                    "stress - baseline rss MB": safe_delta(stress.get("rss_avg_mb_avg"), baseline.get("rss_avg_mb_avg")),
                }
            )
    return rows


def build_quality_checks(rows: list[dict[str, Any]], summary: list[dict[str, Any]]) -> list[dict[str, Any]]:
    checks = []
    for row in rows:
        prefix = {
            "severity": "warning",
            "campaign_kind": row["campaign_kind"],
            "calibration": row["calibration"],
            "campaign_id": row["campaign_id"],
            "scenario": row["scenario"],
            "variant": row["variant"],
            "repeat": row["repeat"],
        }

        artifact_scenario = row["scenario"] in {"scenario-04-cpu-jmh", "scenario-07-virtual-thread-pinning"}

        if row["scenario"] == "scenario-01-startup" and row.get("ready_ms") is None:
            checks.append(prefix | {"check": "missing-startup", "details": "Missing startup.json metrics."})
        if row["scenario"] != "scenario-01-startup" and not artifact_scenario and row.get("req_s") is None:
            checks.append(prefix | {"check": "missing-k6", "details": "Missing k6-summary.json metrics."})

        if not row["calibration"] and row["scenario"] != "scenario-01-startup" and not artifact_scenario and row.get("rss_avg_mb") is None:
            checks.append(prefix | {"check": "missing-memory", "details": "Missing memory-summary.json for measured run."})

        if row["scenario"] == "scenario-07-virtual-thread-pinning":
            if row.get("pinning_summary_status") != "ok":
                checks.append(prefix | {
                    "severity": "error",
                    "check": "pinning-summary",
                    "details": f"pinning-summary.json status is {row.get('pinning_summary_status')}.",
                })
            if row.get("pinning_jfr_status") != "ok":
                checks.append(prefix | {
                    "severity": "error",
                    "check": "pinning-jfr-recording",
                    "details": f"pinning.jfr status is {row.get('pinning_jfr_status')}.",
                })
            if row.get("pinning_jfr_events_status") != "ok":
                checks.append(prefix | {
                    "severity": "error",
                    "check": "pinning-jfr-events",
                    "details": f"jfr-events.txt status is {row.get('pinning_jfr_events_status')}.",
                })
            if row.get("pinning_virtual_thread_pinned_events") is None:
                checks.append(prefix | {
                    "severity": "error",
                    "check": "pinning-event-count",
                    "details": "Missing VirtualThreadPinned event count.",
                })
            pinning_failures = row.get("pinning_failures")
            if pinning_failures is not None and pinning_failures > 0:
                checks.append(prefix | {
                    "severity": "error",
                    "check": "pinning-request-failures",
                    "details": f"Pinning request failures: {pinning_failures:.0f}.",
                })

        fail_rate = row.get("fail_rate_pct")
        if fail_rate is not None and fail_rate > 0.1:
            checks.append(prefix | {"severity": "error", "check": "http-fail-rate", "details": f"HTTP failure rate is {fail_rate:.2f}%."})

        checks_pass = row.get("checks_pass_pct")
        if checks_pass is not None and checks_pass < 99.0:
            checks.append(prefix | {"severity": "error", "check": "checks-pass-rate", "details": f"k6 checks pass rate is {checks_pass:.2f}%."})

        memory_exit = row.get("memory_command_exit_code")
        if memory_exit not in (None, 0):
            checks.append(prefix | {"severity": "error", "check": "memory-command-exit", "details": f"Memory harness command exit code is {memory_exit}."})

        if row.get("container_oom_killed") is True:
            checks.append(prefix | {
                "severity": "error",
                "check": "container-oom-killed",
                "details": "Benchmarked application container was killed by the OOM killer.",
            })

        container_exit_code = row.get("container_exit_code")
        if row["scenario"] != "scenario-01-startup" and container_exit_code not in (None, 0):
            checks.append(prefix | {
                "severity": "error",
                "check": "container-exit-code",
                "details": f"Benchmarked application container exit code is {container_exit_code}.",
            })

        container_error = row.get("container_state_error")
        if container_error:
            checks.append(prefix | {
                "severity": "error",
                "check": "container-state-error",
                "details": f"Benchmarked application container state error: {container_error}",
            })

        if (
            row["scenario"] != "scenario-01-startup"
            and not artifact_scenario
            and row.get("container_state_status") is not None
            and row.get("container_state_status") != "running"
        ):
            checks.append(prefix | {
                "severity": "error",
                "check": "container-not-running-after-measurement",
                "details": f"Container state before cleanup is {row.get('container_state_status')}.",
            })

        samples = row.get("rss_samples")
        if not row["calibration"] and samples is not None and samples < 5:
            checks.append(prefix | {"check": "low-rss-samples", "details": f"Only {samples:.0f} measured RSS samples."})

    for item in summary:
        if item["calibration"]:
            continue
        common = {
            "severity": "warning",
            "campaign_kind": item["campaign_kind"],
            "calibration": item["calibration"],
            "campaign_id": item.get("campaign_id", ""),
            "scenario": item["scenario"],
            "variant": item["variant"],
            "repeat": "",
        }
        req_cv = item.get("req_s_cv_pct")
        if req_cv is not None and req_cv > 10:
            checks.append(common | {"check": "high-throughput-cv", "details": f"Req/s CV is {req_cv:.1f}%."})
        p95_cv = item.get("latency_p95_ms_cv_pct")
        if p95_cv is not None and p95_cv > 25:
            checks.append(common | {"check": "high-p95-cv", "details": f"Latency p95 CV is {p95_cv:.1f}%."})
        if item["scenario"] == "scenario-01-startup":
            ready_cv = item.get("ready_ms_cv_pct")
            if ready_cv is not None and ready_cv > 10:
                checks.append(common | {"check": "high-startup-ready-cv", "details": f"Startup ready-time CV is {ready_cv:.1f}%."})
            startup_rss_cv = item.get("startup_rss_mb_cv_pct")
            if startup_rss_cv is not None and startup_rss_cv > 25:
                checks.append(common | {"check": "high-startup-rss-cv", "details": f"Startup RSS CV is {startup_rss_cv:.1f}%."})

            startup_group = [
                row for row in rows
                if row["campaign_id"] == item.get("campaign_id")
                and row["scenario"] == item["scenario"]
                and row["variant"] == item["variant"]
            ]
            for field, label in [("ready_ms", "ready time"), ("startup_rss_mb", "RSS")]:
                first_values = numeric_values(
                    row.get(field) for row in startup_group if str(row.get("repeat")) == "1"
                )
                later_values = numeric_values(
                    row.get(field) for row in startup_group if str(row.get("repeat")) != "1"
                )
                if not first_values or not later_values:
                    continue
                later_median = statistics.median(later_values)
                if later_median == 0:
                    continue
                gap_pct = abs(first_values[0] - later_median) / later_median * 100
                if gap_pct > 50:
                    checks.append(common | {
                        "check": f"startup-first-repeat-{field}-gap",
                        "details": f"First-repeat startup {label} differs from the later-repeat median by {gap_pct:.1f}%.",
                    })
    return checks


def build_ratio_rows(summary: list[dict[str, Any]]) -> list[dict[str, Any]]:
    rows = []
    by_key = {
        (row["campaign_kind"], row["scenario"], row["variant"]): row
        for row in summary
        if not row["calibration"]
    }

    def add_ratio(
        name: str,
        campaign_kind: str,
        scenario: str,
        numerator_variant: str,
        denominator_variant: str,
        metric: str,
        interpretation: str,
        invert: bool = False,
    ) -> None:
        numerator = by_key.get((campaign_kind, scenario, numerator_variant))
        denominator = by_key.get((campaign_kind, scenario, denominator_variant))
        if not numerator or not denominator:
            return
        numerator_value = numerator.get(metric)
        denominator_value = denominator.get(metric)
        if numerator_value in (None, 0) or denominator_value in (None, 0):
            return
        if invert:
            value = denominator_value / numerator_value
        else:
            value = numerator_value / denominator_value
        rows.append(
            {
                "ratio": name,
                "campaign_kind": campaign_kind,
                "scenario": scenario,
                "metric": metric,
                "numerator_variant": numerator_variant,
                "denominator_variant": denominator_variant,
                "value": value,
                "interpretation": interpretation,
            }
        )

    for model in ["servlet-platform", "servlet-virtual", "reactive"]:
        add_ratio(
            f"{model}: JVM ready / Native ready",
            "baseline",
            "scenario-01-startup",
            f"{model}-native",
            f"{model}-jvm",
            "ready_ms_median",
            "Native startup speedup based on median ready time; higher is better.",
            invert=True,
        )
        add_ratio(
            f"{model}: JVM RSS / Native RSS",
            "baseline",
            "scenario-01-startup",
            f"{model}-native",
            f"{model}-jvm",
            "startup_rss_mb_median",
            "Native startup RSS reduction based on median RSS; higher is better.",
            invert=True,
        )

    for campaign_kind, scenario in [
        ("db-thread-scarcity", "scenario-02-db-io"),
        ("stress", "scenario-03-http-fanout"),
    ]:
        add_ratio(
            "virtual-jvm / platform-jvm throughput",
            campaign_kind,
            scenario,
            "servlet-virtual-jvm",
            "servlet-platform-jvm",
            "req_s_avg",
            "Virtual thread throughput gain over platform threads.",
        )
        add_ratio(
            "reactive-jvm / platform-jvm throughput",
            campaign_kind,
            scenario,
            "reactive-jvm",
            "servlet-platform-jvm",
            "req_s_avg",
            "Reactive throughput gain over platform servlet threads.",
        )
        add_ratio(
            "virtual-native / platform-native throughput",
            campaign_kind,
            scenario,
            "servlet-virtual-native",
            "servlet-platform-native",
            "req_s_avg",
            "Virtual thread throughput gain over platform threads in native runtime.",
        )
        add_ratio(
            "reactive-native / platform-native throughput",
            campaign_kind,
            scenario,
            "reactive-native",
            "servlet-platform-native",
            "req_s_avg",
            "Reactive throughput gain over platform servlet threads in native runtime.",
        )

    for variant_prefix in ["servlet-platform", "servlet-virtual", "reactive"]:
        add_ratio(
            f"{variant_prefix}: Native / JVM memory-bound throughput",
            "baseline",
            "scenario-05-memory-bound",
            f"{variant_prefix}-native",
            f"{variant_prefix}-jvm",
            "req_s_avg",
            "Native throughput relative to JVM in memory-bound scenario.",
        )

    add_ratio(
        "cpu-control virtual-jvm / platform-jvm throughput",
        "cpu-control",
        "scenario-04-cpu-bound",
        "servlet-virtual-jvm",
        "servlet-platform-jvm",
        "req_s_avg",
        "CPU-bound control should stay close to 1.0.",
    )
    add_ratio(
        "cpu-control reactive-jvm / platform-jvm throughput",
        "cpu-control",
        "scenario-04-cpu-bound",
        "reactive-jvm",
        "servlet-platform-jvm",
        "req_s_avg",
        "CPU-bound control should stay close to 1.0.",
    )
    return rows


def write_bar_chart(path: Path, spec: ChartSpec, rows: list[dict[str, Any]]) -> None:
    rows = sorted(rows, key=lambda row: variant_sort_key(row["variant"]))
    values = [(row["variant"], to_float(row.get(spec.metric))) for row in rows]
    values = [(label, value) for label, value in values if value is not None]
    if not values:
        return

    width = 900
    row_height = 42
    top = 96
    left = 230
    right = 40
    bottom = 44
    chart_width = width - left - right
    height = top + bottom + row_height * len(values)
    max_value = max(value for _, value in values) or 1.0
    max_value *= 1.12

    parts = [
        svg_header(width, height),
        f'<text x="24" y="36" class="title">{escape(spec.title)}</text>',
        f'<text x="24" y="62" class="subtitle">{escape(spec.subtitle)}</text>',
        f'<text x="{left}" y="84" class="axis">0</text>',
        f'<text x="{left + chart_width - 42}" y="84" class="axis">{format_number(max_value)} {escape(spec.unit)}</text>',
        f'<line x1="{left}" y1="90" x2="{left + chart_width}" y2="90" class="grid" />',
    ]

    for index, (label, value) in enumerate(values):
        y = top + index * row_height
        bar_width = max(2, chart_width * value / max_value)
        color = VARIANT_COLORS.get(label, "#64748b")
        parts.extend(
            [
                f'<text x="24" y="{y + 24}" class="label">{escape(label)}</text>',
                f'<rect x="{left}" y="{y + 6}" width="{chart_width}" height="24" rx="4" class="bar-bg" />',
                f'<rect x="{left}" y="{y + 6}" width="{bar_width:.2f}" height="24" rx="4" fill="{color}" />',
                f'<text x="{left + bar_width + 8}" y="{y + 24}" class="value">{format_number(value)} {escape(spec.unit)}</text>',
            ]
        )

    if spec.lower_is_better:
        parts.append(f'<text x="24" y="{height - 18}" class="hint">Niższa wartość jest lepsza.</text>')
    else:
        parts.append(f'<text x="24" y="{height - 18}" class="hint">Wyższa wartość jest lepsza.</text>')

    parts.append("</svg>")
    path.write_text("\n".join(parts), encoding="utf-8")


def write_repeat_chart(path: Path, spec: ChartSpec, rows: list[dict[str, Any]], metric: str) -> None:
    grouped: dict[str, list[float]] = defaultdict(list)
    for row in rows:
        value = to_float(row.get(metric))
        if value is not None:
            grouped[row["variant"]].append(value)

    values = [
        (variant, sorted(grouped[variant]))
        for variant in sorted(grouped, key=variant_sort_key)
        if grouped[variant]
    ]
    if not values:
        return

    width = 900
    row_height = 42
    top = 96
    left = 230
    right = 40
    bottom = 44
    chart_width = width - left - right
    height = top + bottom + row_height * len(values)
    max_value = max(max(points) for _, points in values) or 1.0
    max_value *= 1.12

    parts = [
        svg_header(width, height),
        f'<text x="24" y="36" class="title">{escape(spec.title)}: rozrzut powtórzeń</text>',
        f'<text x="24" y="62" class="subtitle">{escape(chart_subtitle(spec.campaign_kind, spec.scenario, "średnia i rozrzut"))}</text>',
        f'<line x1="{left}" y1="90" x2="{left + chart_width}" y2="90" class="grid" />',
    ]

    for index, (variant, points) in enumerate(values):
        y = top + index * row_height + 18
        color = VARIANT_COLORS.get(variant, "#64748b")
        min_x = left + chart_width * min(points) / max_value
        max_x = left + chart_width * max(points) / max_value
        avg = statistics.fmean(points)
        avg_x = left + chart_width * avg / max_value
        parts.append(f'<text x="24" y="{y + 4}" class="label">{escape(variant)}</text>')
        parts.append(f'<line x1="{min_x:.2f}" y1="{y}" x2="{max_x:.2f}" y2="{y}" stroke="#94a3b8" stroke-width="2" />')
        for point_index, point in enumerate(points):
            x = left + chart_width * point / max_value
            jitter = (point_index - (len(points) - 1) / 2) * 5
            parts.append(f'<circle cx="{x:.2f}" cy="{y + jitter:.2f}" r="5" fill="{color}" opacity="0.85" />')
        parts.append(f'<circle cx="{avg_x:.2f}" cy="{y}" r="7" fill="#0f172a" />')
        parts.append(f'<text x="{max_x + 10:.2f}" y="{y + 4}" class="value">śr. {format_number(avg)} {escape(spec.unit)}</text>')

    parts.append(f'<text x="24" y="{height - 18}" class="hint">Czarny punkt oznacza średnią.</text>')
    parts.append("</svg>")
    path.write_text("\n".join(parts), encoding="utf-8")


def write_line_chart(
    path: Path,
    title: str,
    subtitle: str,
    rows: list[dict[str, Any]],
    x_column: str,
    x_label: str,
    y_label: str,
) -> None:
    series: dict[str, list[tuple[float, float]]] = defaultdict(list)
    for row in rows:
        x_value = to_float(row.get(x_column))
        y_value = to_float(row.get("req_s_avg"))
        variant = row.get("variant")
        if x_value is None or y_value is None or variant is None:
            continue
        series[str(variant)].append((x_value, y_value))

    series = {
        variant: sorted(points)
        for variant, points in sorted(series.items(), key=lambda item: variant_sort_key(item[0]))
        if points
    }
    if not series:
        return

    all_points = [point for points in series.values() for point in points]
    min_x = min(x for x, _ in all_points)
    max_x = max(x for x, _ in all_points)
    min_y = 0.0
    max_y = max(y for _, y in all_points) * 1.15
    if max_x == min_x:
        max_x = min_x + 1
    if max_y == min_y:
        max_y = min_y + 1

    width = 1124
    height = 562
    left = 88
    right = 260
    top = 92
    bottom = 76
    chart_width = width - left - right
    chart_height = height - top - bottom

    def sx(value: float) -> float:
        return left + (value - min_x) / (max_x - min_x) * chart_width

    def sy(value: float) -> float:
        return top + chart_height - (value - min_y) / (max_y - min_y) * chart_height

    parts = [
        svg_header(width, height),
        f'<text x="24" y="36" class="title">{escape(title)}</text>',
        f'<text x="24" y="62" class="subtitle">{escape(subtitle)}</text>',
        f'<line x1="{left}" y1="{top + chart_height}" x2="{left + chart_width}" y2="{top + chart_height}" class="grid" />',
        f'<line x1="{left}" y1="{top}" x2="{left}" y2="{top + chart_height}" class="grid" />',
        f'<text x="{left}" y="{height - 30}" class="axis">{escape(x_label)}</text>',
        f'<text x="24" y="{top + chart_height + 4}" class="axis">0 żąd./s</text>',
        f'<text x="24" y="{top + 4}" class="axis">{format_number(max_y)} żąd./s</text>',
        f'<text x="{left + chart_width - 135}" y="{height - 30}" class="axis">{escape(format_number(max_x))}</text>',
    ]

    x_ticks = sorted({x for x, _ in all_points})
    for tick in x_ticks:
        x = sx(tick)
        parts.append(f'<line x1="{x:.2f}" y1="{top}" x2="{x:.2f}" y2="{top + chart_height}" class="grid" opacity="0.55" />')
        parts.append(f'<text x="{x - 8:.2f}" y="{top + chart_height + 22}" class="axis">{format_number(tick)}</text>')

    for variant, points in series.items():
        color = VARIANT_COLORS.get(variant, "#64748b")
        coords = [(sx(x), sy(y), y) for x, y in points]
        if len(coords) > 1:
            polyline = " ".join(f"{x:.2f},{y:.2f}" for x, y, _ in coords)
            parts.append(f'<polyline points="{polyline}" fill="none" stroke="{color}" stroke-width="3" />')
        for x, y, value in coords:
            parts.append(f'<circle cx="{x:.2f}" cy="{y:.2f}" r="6" fill="{color}" />')
            parts.append(f'<text x="{x + 8:.2f}" y="{y - 8:.2f}" class="value">{format_number(value)}</text>')

    legend_x = width - right + 34
    legend_y = top
    for index, variant in enumerate(series):
        y = legend_y + index * 24
        parts.append(f'<circle cx="{legend_x}" cy="{y}" r="5" fill="{VARIANT_COLORS.get(variant, "#64748b")}" />')
        parts.append(f'<text x="{legend_x + 12}" y="{y + 4}" class="axis">{escape(variant)}</text>')

    parts.append(f'<text x="24" y="{height - 16}" class="hint">{escape(y_label)}; wyższa wartość jest lepsza.</text>')
    parts.append("</svg>")
    path.write_text("\n".join(parts), encoding="utf-8")


def write_ratio_chart(path: Path, title: str, subtitle: str, rows: list[dict[str, Any]]) -> None:
    values = [(ratio_chart_label(row), to_float(row.get("value"))) for row in rows]
    values = [(label, value) for label, value in values if value is not None]
    if not values:
        return

    width = 990
    row_height = 44
    top = 96
    left = 390
    right = 30
    bottom = 50
    chart_width = width - left - right
    height = top + bottom + row_height * len(values)
    max_value = max(value for _, value in values) or 1.0
    max_value = max(max_value * 1.12, 1.12)
    one_x = left + chart_width * 1.0 / max_value

    parts = [
        svg_header(width, height),
        f'<text x="24" y="36" class="title">{escape(title)}</text>',
        f'<text x="24" y="62" class="subtitle">{escape(subtitle)}</text>',
        f'<line x1="{one_x:.2f}" y1="84" x2="{one_x:.2f}" y2="{height - bottom + 8}" stroke="#0f172a" stroke-width="1" stroke-dasharray="4 4" />',
        f'<text x="{one_x + 6:.2f}" y="84" class="axis">1.0x</text>',
    ]

    for index, (label, value) in enumerate(values):
        y = top + index * row_height
        bar_width = max(2, chart_width * value / max_value)
        color = "#2563eb" if value >= 1 else "#ef4444"
        parts.extend(
            [
                f'<text x="24" y="{y + 24}" class="label">{escape(short_label(label, 52))}</text>',
                f'<rect x="{left}" y="{y + 6}" width="{chart_width}" height="24" rx="4" class="bar-bg" />',
                f'<rect x="{left}" y="{y + 6}" width="{bar_width:.2f}" height="24" rx="4" fill="{color}" />',
                f'<text x="{left + bar_width + 8}" y="{y + 24}" class="value">{format_number(value)}x</text>',
            ]
        )

    parts.append(f'<text x="24" y="{height - 18}" class="hint">Linia 1.0x oznacza brak różnicy.</text>')
    parts.append("</svg>")
    path.write_text("\n".join(parts), encoding="utf-8")


def write_scatter_chart(path: Path, campaign_kind: str, scenario: str, rows: list[dict[str, Any]]) -> None:
    points = [
        (row["variant"], to_float(row.get("rss_avg_mb_avg")), to_float(row.get("req_s_avg")))
        for row in sorted(rows, key=lambda item: variant_sort_key(item["variant"]))
    ]
    points = [(variant, rss, throughput) for variant, rss, throughput in points if rss is not None and throughput is not None]
    if not points:
        return

    width = 980
    height = 560
    left = 86
    right = 210
    top = 92
    bottom = 72
    chart_width = width - left - right
    chart_height = height - top - bottom
    min_x = min(rss for _, rss, _ in points)
    max_x = max(rss for _, rss, _ in points)
    min_y = 0.0
    max_y = max(throughput for _, _, throughput in points) * 1.15
    if max_x == min_x:
        max_x = min_x + 1
    if max_y == min_y:
        max_y = min_y + 1

    def sx(value: float) -> float:
        return left + (value - min_x) / (max_x - min_x) * chart_width

    def sy(value: float) -> float:
        return top + chart_height - (value - min_y) / (max_y - min_y) * chart_height

    title = f"{SCENARIO_LABELS.get(scenario, scenario)}: przepustowość względem RSS"
    subtitle = chart_subtitle(campaign_kind, scenario, "średnia")
    parts = [
        svg_header(width, height),
        f'<text x="24" y="36" class="title">{escape(title)}</text>',
        f'<text x="24" y="62" class="subtitle">{escape(subtitle)}</text>',
        f'<line x1="{left}" y1="{top + chart_height}" x2="{left + chart_width}" y2="{top + chart_height}" class="grid" />',
        f'<line x1="{left}" y1="{top}" x2="{left}" y2="{top + chart_height}" class="grid" />',
        f'<text x="{left}" y="{height - 28}" class="axis">{format_number(min_x)} MB</text>',
        f'<text x="{left + chart_width - 50}" y="{height - 28}" class="axis">{format_number(max_x)} MB</text>',
        f'<text x="24" y="{top + chart_height + 4}" class="axis">0 żąd./s</text>',
        f'<text x="24" y="{top + 4}" class="axis">{format_number(max_y)} żąd./s</text>',
    ]

    for variant, rss, throughput in points:
        color = VARIANT_COLORS.get(variant, "#64748b")
        x = sx(rss)
        y = sy(throughput)
        parts.append(f'<circle cx="{x:.2f}" cy="{y:.2f}" r="8" fill="{color}" opacity="0.9" />')
        parts.append(f'<text x="{x + 10:.2f}" y="{y + 4:.2f}" class="value">{escape(variant)}</text>')

    legend_x = width - right + 24
    legend_y = top
    for index, (variant, _, _) in enumerate(points):
        y = legend_y + index * 24
        parts.append(f'<circle cx="{legend_x}" cy="{y}" r="5" fill="{VARIANT_COLORS.get(variant, "#64748b")}" />')
        parts.append(f'<text x="{legend_x + 12}" y="{y + 4}" class="axis">{escape(variant)}</text>')

    parts.append(f'<text x="24" y="{height - 16}" class="hint">Punkty wyżej i bardziej po lewej są korzystniejsze.</text>')
    parts.append("</svg>")
    path.write_text("\n".join(parts), encoding="utf-8")


def write_markdown(
    path: Path,
    results_dir: Path,
    rows: list[dict[str, Any]],
    canonical_tables: dict[str, list[dict[str, Any]]],
    quality: list[dict[str, Any]],
    ratios: list[dict[str, Any]],
    thesis_rows: list[dict[str, Any]],
    recommended_material: list[dict[str, Any]],
    steady_state_ratios: list[dict[str, Any]],
    mechanism_notes: list[dict[str, Any]],
    quality_notes: list[dict[str, Any]],
    recommended_figures: list[dict[str, Any]],
    scenario_interpretation: list[dict[str, Any]],
    hypothesis_verification: list[dict[str, Any]],
    chapter_map: list[dict[str, Any]],
    tradeoff_summary: list[dict[str, Any]],
    long_run_comparison: list[dict[str, Any]],
    safe_claims: list[dict[str, Any]],
    limitations: list[dict[str, Any]],
    draft_paragraphs: list[dict[str, Any]],
    campaign_config: list[dict[str, Any]],
    baseline_stress: list[dict[str, Any]],
    jmh_summary: list[dict[str, Any]],
    pinning_summary: list[dict[str, Any]],
    chart_files: list[FigureEntry],
    out_dir: Path,
) -> None:
    lines = [
        f"# Benchmark report: `{results_dir.name}`",
        "",
        f"Generated at: `{datetime.now().isoformat(timespec='seconds')}`",
        "",
        "## Overview",
        "",
    ]
    lines.extend(markdown_overview(rows, quality))
    if thesis_rows:
        lines.extend(["", "## Thesis Summary", ""])
        lines.extend(markdown_table(thesis_rows))
        lines.append("")

    if scenario_interpretation:
        lines.extend(["", "## Scenario Interpretation Matrix", ""])
        lines.extend(markdown_table(scenario_interpretation))
        lines.append("")

    if hypothesis_verification:
        lines.extend(["## Hypothesis Verification", ""])
        lines.extend(markdown_table(hypothesis_verification))
        lines.append("")

    if chapter_map:
        lines.extend(["## Thesis Chapter Map", ""])
        lines.extend(markdown_table(chapter_map))
        lines.append("")

    if tradeoff_summary:
        lines.extend(["## Throughput Latency RSS Trade-Offs", ""])
        lines.extend(markdown_table(tradeoff_summary))
        lines.append("")

    if long_run_comparison:
        lines.extend(["## Short Vs Steady-State Comparison", ""])
        lines.extend(markdown_table(long_run_comparison))
        lines.append("")

    if safe_claims:
        lines.extend(["## Safe Claims For Thesis", ""])
        lines.extend(markdown_table(safe_claims))
        lines.append("")

    if limitations:
        lines.extend(["## Limitations And Threats To Validity", ""])
        lines.extend(markdown_table(limitations))
        lines.append("")

    if draft_paragraphs:
        lines.extend(["## Draft Thesis Paragraphs", ""])
        for row in draft_paragraphs:
            lines.extend([f"### {row.get('section')}: {row.get('purpose')}", ""])
            lines.extend([str(row.get("draft_text") or ""), ""])

    if recommended_material:
        lines.extend(["", "## Recommended Thesis Material", ""])
        lines.extend(markdown_table(recommended_material))
        lines.append("")

    if steady_state_ratios:
        lines.extend(["## Steady-State Ratios", ""])
        lines.extend(markdown_table(steady_state_ratios))
        lines.append("")

    if mechanism_notes:
        lines.extend(["## Mechanism Notes", ""])
        lines.extend(markdown_table(mechanism_notes))
        lines.append("")

    if quality_notes:
        lines.extend(["## Quality Notes", ""])
        lines.extend(markdown_table(quality_notes))
        lines.append("")

    if recommended_figures:
        lines.extend(["## Recommended Figures For Thesis", ""])
        lines.extend(markdown_table(recommended_figures))
        lines.append("")

    lines.extend(["", "## Figures", ""])
    for figure in chart_files:
        rel = figure.path.relative_to(out_dir)
        lines.extend([f"### {figure.title}", "", figure.subtitle, "", f"![{figure.title}]({rel.as_posix()})", ""])

    lines.extend(["## Thesis Tables", ""])
    for table_name, table_rows in canonical_tables.items():
        if not table_rows:
            continue
        lines.append(f"### {table_name}")
        lines.append("")
        lines.extend(markdown_table(compact_table_rows(table_rows)))
        lines.append("")

    if ratios:
        lines.extend(["## Ratios", ""])
        lines.extend(markdown_table(format_ratio_rows(ratios)))
        lines.append("")

    if baseline_stress:
        lines.extend(["## Baseline Vs Stress", ""])
        lines.extend(markdown_table(baseline_stress))
        lines.append("")

    if jmh_summary:
        lines.extend(["## JMH CPU Reference", ""])
        lines.extend(markdown_table(jmh_summary))
        lines.append("")

    if pinning_summary:
        lines.extend(["## Virtual Thread Pinning", ""])
        lines.extend(markdown_table(pinning_summary))
        lines.append("")

    if campaign_config:
        lines.extend(["## Campaign Configuration", ""])
        lines.extend(markdown_table(campaign_config))
        lines.append("")

    if quality:
        lines.extend(["## Quality Checks", ""])
        lines.extend(markdown_table(quality))
        lines.append("")
    else:
        lines.extend(["## Quality Checks", "", "No warnings or errors detected.", ""])

    path.write_text("\n".join(lines), encoding="utf-8")


def write_html(
    path: Path,
    results_dir: Path,
    rows: list[dict[str, Any]],
    canonical_tables: dict[str, list[dict[str, Any]]],
    quality: list[dict[str, Any]],
    ratios: list[dict[str, Any]],
    thesis_rows: list[dict[str, Any]],
    recommended_material: list[dict[str, Any]],
    steady_state_ratios: list[dict[str, Any]],
    mechanism_notes: list[dict[str, Any]],
    quality_notes: list[dict[str, Any]],
    recommended_figures: list[dict[str, Any]],
    scenario_interpretation: list[dict[str, Any]],
    hypothesis_verification: list[dict[str, Any]],
    chapter_map: list[dict[str, Any]],
    tradeoff_summary: list[dict[str, Any]],
    long_run_comparison: list[dict[str, Any]],
    safe_claims: list[dict[str, Any]],
    limitations: list[dict[str, Any]],
    draft_paragraphs: list[dict[str, Any]],
    campaign_config: list[dict[str, Any]],
    baseline_stress: list[dict[str, Any]],
    jmh_summary: list[dict[str, Any]],
    pinning_summary: list[dict[str, Any]],
    chart_files: list[FigureEntry],
    out_dir: Path,
) -> None:
    cards = overview_cards(rows, quality)
    figure_html = []
    for figure in chart_files:
        rel = figure.path.relative_to(out_dir).as_posix()
        figure_html.append(
            "\n".join(
                [
                    '<section class="panel">',
                    f'  <h2>{escape(figure.title)}</h2>',
                    f'  <p>{escape(figure.subtitle)}</p>',
                    f'  <img src="{escape(rel)}" alt="{escape(figure.title)}" />',
                    '</section>',
                ]
            )
        )

    table_html = []
    for table_name, table_rows in canonical_tables.items():
        if not table_rows:
            continue
        table_html.append(
            "\n".join(
                [
                    '<section class="panel">',
                    f'  <h2>{escape(table_name)}</h2>',
                    f'  {html_table(compact_table_rows(table_rows))}',
                    '</section>',
                ]
            )
        )

    ratios_html = html_table(format_ratio_rows(ratios)) if ratios else "<p>No ratios available.</p>"
    thesis_html = html_table(thesis_rows) if thesis_rows else "<p>No thesis summary available.</p>"
    scenario_interpretation_html = html_table(scenario_interpretation) if scenario_interpretation else "<p>No scenario interpretation available.</p>"
    hypothesis_verification_html = html_table(hypothesis_verification) if hypothesis_verification else "<p>No hypothesis verification available.</p>"
    chapter_map_html = html_table(chapter_map) if chapter_map else "<p>No chapter map available.</p>"
    tradeoff_summary_html = html_table(tradeoff_summary) if tradeoff_summary else "<p>No trade-off summary available.</p>"
    long_run_comparison_html = html_table(long_run_comparison) if long_run_comparison else "<p>No short/steady comparison available.</p>"
    safe_claims_html = html_table(safe_claims) if safe_claims else "<p>No safe claims available.</p>"
    limitations_html = html_table(limitations) if limitations else "<p>No limitations available.</p>"
    draft_paragraphs_html = html_table(draft_paragraphs) if draft_paragraphs else "<p>No draft paragraphs available.</p>"
    recommended_material_html = html_table(recommended_material) if recommended_material else "<p>No recommendations available.</p>"
    steady_state_ratios_html = html_table(steady_state_ratios) if steady_state_ratios else "<p>No steady-state ratios available.</p>"
    mechanism_notes_html = html_table(mechanism_notes) if mechanism_notes else "<p>No mechanism notes available.</p>"
    quality_notes_html = html_table(quality_notes) if quality_notes else "<p>No quality notes available.</p>"
    recommended_figures_html = html_table(recommended_figures) if recommended_figures else "<p>No figure recommendations available.</p>"
    baseline_stress_html = html_table(baseline_stress) if baseline_stress else "<p>No baseline/stress comparison available.</p>"
    jmh_html = html_table(jmh_summary) if jmh_summary else "<p>No JMH results available.</p>"
    pinning_html = html_table(pinning_summary) if pinning_summary else "<p>No pinning results available.</p>"
    campaign_config_html = html_table(campaign_config) if campaign_config else "<p>No campaign config available.</p>"
    quality_html = html_table(quality) if quality else "<p>No warnings or errors detected.</p>"

    document = f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Benchmark report - {escape(results_dir.name)}</title>
  <style>
    :root {{
      color-scheme: light;
      --bg: #f8fafc;
      --panel: #ffffff;
      --text: #0f172a;
      --muted: #64748b;
      --line: #e2e8f0;
      --accent: #2563eb;
    }}
    body {{
      margin: 0;
      background: var(--bg);
      color: var(--text);
      font: 14px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
    }}
    header {{
      padding: 32px 40px 20px;
      border-bottom: 1px solid var(--line);
      background: #fff;
    }}
    main {{
      max-width: 1180px;
      margin: 0 auto;
      padding: 24px;
    }}
    h1 {{
      margin: 0 0 8px;
      font-size: 28px;
      letter-spacing: 0;
    }}
    h2 {{
      margin: 0 0 8px;
      font-size: 18px;
      letter-spacing: 0;
    }}
    p {{
      margin: 0 0 12px;
      color: var(--muted);
    }}
    .cards {{
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
      gap: 12px;
      margin-bottom: 20px;
    }}
    .card, .panel {{
      background: var(--panel);
      border: 1px solid var(--line);
      border-radius: 8px;
      box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
    }}
    .card {{
      padding: 14px 16px;
    }}
    .card .value {{
      font-size: 24px;
      font-weight: 700;
    }}
    .card .label {{
      color: var(--muted);
      font-size: 13px;
    }}
    .panel {{
      padding: 18px;
      margin-bottom: 18px;
      overflow-x: auto;
    }}
    img {{
      max-width: 100%;
      height: auto;
      display: block;
    }}
    table {{
      border-collapse: collapse;
      width: 100%;
      min-width: 760px;
      font-size: 13px;
    }}
    th, td {{
      border-bottom: 1px solid var(--line);
      padding: 8px 10px;
      text-align: left;
      vertical-align: top;
      white-space: normal;
    }}
    td {{
      max-width: 620px;
    }}
    th {{
      background: #f8fafc;
      color: #334155;
      font-weight: 650;
    }}
    code {{
      background: #e2e8f0;
      padding: 2px 5px;
      border-radius: 4px;
    }}
  </style>
</head>
<body>
  <header>
    <h1>Benchmark report</h1>
    <p>Source: <code>{escape(str(results_dir))}</code> · generated {escape(datetime.now().isoformat(timespec='seconds'))}</p>
  </header>
  <main>
    <section class="cards">{cards}</section>
    <section class="panel">
      <h2>Thesis summary</h2>
      {thesis_html}
    </section>
    <section class="panel">
      <h2>Scenario interpretation matrix</h2>
      {scenario_interpretation_html}
    </section>
    <section class="panel">
      <h2>Hypothesis verification</h2>
      {hypothesis_verification_html}
    </section>
    <section class="panel">
      <h2>Thesis chapter map</h2>
      {chapter_map_html}
    </section>
    <section class="panel">
      <h2>Throughput, latency and RSS trade-offs</h2>
      {tradeoff_summary_html}
    </section>
    <section class="panel">
      <h2>Short vs steady-state comparison</h2>
      {long_run_comparison_html}
    </section>
    <section class="panel">
      <h2>Safe claims for thesis</h2>
      {safe_claims_html}
    </section>
    <section class="panel">
      <h2>Limitations and threats to validity</h2>
      {limitations_html}
    </section>
    <section class="panel">
      <h2>Draft thesis paragraphs</h2>
      {draft_paragraphs_html}
    </section>
    <section class="panel">
      <h2>Recommended thesis material</h2>
      {recommended_material_html}
    </section>
    <section class="panel">
      <h2>Steady-state ratios</h2>
      {steady_state_ratios_html}
    </section>
    <section class="panel">
      <h2>Mechanism notes</h2>
      {mechanism_notes_html}
    </section>
    <section class="panel">
      <h2>Quality notes</h2>
      {quality_notes_html}
    </section>
    <section class="panel">
      <h2>Recommended figures for thesis</h2>
      {recommended_figures_html}
    </section>
    {''.join(figure_html)}
    {''.join(table_html)}
    <section class="panel">
      <h2>Ratios</h2>
      {ratios_html}
    </section>
    <section class="panel">
      <h2>Baseline vs stress</h2>
      {baseline_stress_html}
    </section>
    <section class="panel">
      <h2>JMH CPU reference</h2>
      {jmh_html}
    </section>
    <section class="panel">
      <h2>Virtual thread pinning</h2>
      {pinning_html}
    </section>
    <section class="panel">
      <h2>Campaign configuration</h2>
      {campaign_config_html}
    </section>
    <section class="panel">
      <h2>Quality checks</h2>
      {quality_html}
    </section>
  </main>
</body>
</html>
"""
    path.write_text(document, encoding="utf-8")


def compact_table_rows(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    compact = []
    for row in sorted(
        rows,
        key=lambda item: (
            str(item.get("campaign_id", "")),
            str(item.get("scenario", "")),
            variant_sort_key(str(item["variant"])),
        ),
    ):
        if row.get("campaign_kind") in CONTROL_MATRIX_KINDS:
            compact.append(
                {
                    "campaign": row.get("campaign_id"),
                    "scenario": row.get("scenario"),
                    "variant": row.get("variant"),
                    "repeats": row.get("repeats"),
                    "VUS": row.get("vus"),
                    "duration": row.get("duration"),
                    "delay ms": row.get("delay_ms"),
                    "records": row.get("records"),
                    "DB pool": row.get("db_pool"),
                    "Tomcat workers": row.get("platform_tomcat_threads"),
                    "ready median ms": row.get("ready_ms_median"),
                    "startup RSS median MB": row.get("startup_rss_mb_median"),
                    "req/s": row.get("req_s_avg"),
                    "lat p95 ms": row.get("latency_p95_ms_avg"),
                    "fail %": row.get("fail_rate_pct_avg"),
                    "rss avg MB": row.get("rss_avg_mb_avg"),
                    "cpu avg %": row.get("cpu_avg_pct_avg"),
                    "cv req/s %": row.get("req_s_cv_pct"),
                    "cv p95 %": row.get("latency_p95_ms_cv_pct"),
                }
            )
            continue

        if row.get("scenario") == "scenario-01-startup":
            compact.append(
                {
                    "variant": row.get("variant"),
                    "repeats": row.get("repeats"),
                    "ready avg ms": row.get("ready_ms_avg"),
                    "ready median ms": row.get("ready_ms_median"),
                    "first req avg ms": row.get("first_req_ms_avg"),
                    "first req median ms": row.get("first_req_ms_median"),
                    "first latency avg ms": row.get("first_req_latency_ms_avg"),
                    "rss avg MB": row.get("startup_rss_mb_avg"),
                    "rss median MB": row.get("startup_rss_mb_median"),
                    "cv ready %": row.get("ready_ms_cv_pct"),
                    "cv RSS %": row.get("startup_rss_mb_cv_pct"),
                }
            )
            continue

        compact.append(
            {
                "variant": row.get("variant"),
                "repeats": row.get("repeats"),
                "ready ms": row.get("ready_ms_avg"),
                "req/s": row.get("req_s_avg"),
                "lat avg ms": row.get("latency_avg_ms_avg"),
                "lat p95 ms": row.get("latency_p95_ms_avg"),
                "fail %": row.get("fail_rate_pct_avg"),
                "checks %": row.get("checks_pass_pct_avg"),
                "rss avg MB": row.get("rss_avg_mb_avg") or row.get("startup_rss_mb_avg"),
                "rss p95 MB": row.get("rss_p95_mb_avg"),
                "cpu avg %": row.get("cpu_avg_pct_avg"),
                "cv req/s %": row.get("req_s_cv_pct"),
                "cv p95 %": row.get("latency_p95_ms_cv_pct"),
            }
        )
    return compact


def format_ratio_rows(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    return [
        {
            "ratio": row["ratio"],
            "campaign": row["campaign_kind"],
            "scenario": row["scenario"],
            "value": row["value"],
            "interpretation": row["interpretation"],
        }
        for row in rows
    ]


def ratio_value(ratios: list[dict[str, Any]], name: str, campaign_kind: str, scenario: str) -> str:
    for row in ratios:
        if row["ratio"] == name and row["campaign_kind"] == campaign_kind and row["scenario"] == scenario:
            value = to_float(row.get("value"))
            if value is None:
                return "n/a"
            return f"{format_number(value)}x"
    return "n/a"


def ratio_chart_groups() -> list[tuple[Any, str, str, str]]:
    return [
        (
            lambda row: row["scenario"] == "scenario-01-startup",
            "ratio-native-startup-i-rss",
            "Ilorazy: zimny start i RSS dla GraalVM Native Image",
            chart_subtitle("baseline", "scenario-01-startup", "iloraz median"),
        ),
        (
            lambda row: row["campaign_kind"] in {"db-thread-scarcity", "stress"}
            and row["scenario"] in {"scenario-02-db-io", "scenario-03-http-fanout"},
            "ratio-virtual-reactive-vs-platform-dla-i-o",
            "Ilorazy: wątki wirtualne i model reaktywny względem platformowego dla we/wy",
            "Kampania kontrolna oraz kampania wysokiego obciążenia; scenariusze 02-03 - BD we/wy i komunikacja HTTP; ilorazy średnich z powtórzeń",
        ),
        (
            lambda row: row["scenario"] in {"scenario-04-cpu-bound", "scenario-05-memory-bound"},
            "ratio-cpu-i-memory-trade-offs",
            "Ilorazy: kompromisy scenariusza procesorowego i pamięciowego",
            "Kampania kontrolna oraz kampania bazowa; scenariusze 04-05 - scenariusz procesorowy i scenariusz pamięciowy; ilorazy średnich z powtórzeń",
        ),
    ]


def ratio_chart_label(row: dict[str, Any]) -> str:
    label = str(row.get("ratio", ""))
    context = {
        ("db-thread-scarcity", "scenario-02-db-io"): "BD we/wy, ograniczone wątki obsługi",
        ("stress", "scenario-03-http-fanout"): "Komunikacja HTTP, wysokie obciążenie",
    }.get((row.get("campaign_kind"), row.get("scenario")))
    if context:
        if label.endswith(" throughput"):
            label = label[: -len(" throughput")]
        label = label.replace("virtual", "wątki wirtualne")
        label = label.replace("reactive", "model reaktywny")
        label = label.replace("platform", "model platformowy")
        return f"{context}: {label}"
    if row.get("scenario") == "scenario-05-memory-bound":
        memory_labels = {
            "servlet-platform: Native / JVM memory-bound throughput": "Scenariusz pamięciowy: model platformowy Native Image/JVM",
            "servlet-virtual: Native / JVM memory-bound throughput": "Scenariusz pamięciowy: wątki wirtualne Native Image/JVM",
            "reactive: Native / JVM memory-bound throughput": "Scenariusz pamięciowy: model reaktywny Native Image/JVM",
        }
        return memory_labels.get(label, label)
    if (row.get("campaign_kind"), row.get("scenario")) == ("cpu-control", "scenario-04-cpu-bound"):
        cpu_labels = {
            "cpu-control virtual-jvm / platform-jvm throughput": "Kontrola procesorowa: wątki wirtualne/model platformowy JVM",
            "cpu-control reactive-jvm / platform-jvm throughput": "Kontrola procesorowa: model reaktywny/model platformowy JVM",
        }
        return cpu_labels.get(label, label)
    return label


def raw_metric_name(summary_metric: str) -> str | None:
    for suffix in ["_avg", "_median", "_min", "_max"]:
        if summary_metric.endswith(suffix):
            candidate = summary_metric.removesuffix(suffix)
            if candidate in NUMERIC_FIELDS:
                return candidate
    return None


def merge_generator_env(rows: list[dict[str, Any]]) -> dict[str, Any]:
    merged: dict[str, Any] = {}
    for row in rows:
        env = row.get("generator_env")
        if isinstance(env, dict):
            for key, value in env.items():
                merged.setdefault(str(key), value)
    return merged


def repeats_descriptor(rows: list[dict[str, Any]]) -> str:
    counts = []
    by_variant: dict[str, set[Any]] = defaultdict(set)
    for row in rows:
        by_variant[row["variant"]].add(row["repeat"])
    for variant in sorted(by_variant, key=variant_sort_key):
        counts.append(len(by_variant[variant]))
    return "/".join(str(count) for count in sorted(set(counts))) if counts else ""


def first_non_empty(values: Any) -> Any:
    for value in values:
        if value not in (None, "", "none", "null"):
            return value
    return None


def safe_ratio(numerator: Any, denominator: Any) -> float | None:
    numerator_value = to_float(numerator)
    denominator_value = to_float(denominator)
    if numerator_value is None or denominator_value in (None, 0):
        return None
    return numerator_value / denominator_value


def safe_delta(value: Any, baseline: Any) -> float | None:
    value_number = to_float(value)
    baseline_number = to_float(baseline)
    if value_number is None or baseline_number is None:
        return None
    return value_number - baseline_number


def markdown_overview(rows: list[dict[str, Any]], quality: list[dict[str, Any]]) -> list[str]:
    measured = [row for row in rows if not row["calibration"]]
    campaigns = sorted({row["campaign_id"] for row in rows})
    image_tags = sorted({row["image_tag"] for row in rows if row.get("image_tag")})
    commits = sorted({row["commit"] for row in rows if row.get("commit")})
    return [
        f"- Runs: `{len(rows)}`",
        f"- Measured runs: `{len(measured)}`",
        f"- Campaigns: `{len(campaigns)}`",
        f"- Quality findings: `{len(quality)}`",
        f"- Image tags: `{', '.join(image_tags) if image_tags else 'n/a'}`",
        f"- Commits: `{', '.join(short_sha(commit) for commit in commits) if commits else 'n/a'}`",
    ]


def overview_cards(rows: list[dict[str, Any]], quality: list[dict[str, Any]]) -> str:
    measured = [row for row in rows if not row["calibration"]]
    campaigns = {row["campaign_id"] for row in rows}
    scenarios = {row["scenario"] for row in rows}
    variants = {row["variant"] for row in rows}
    errors = [item for item in quality if item.get("severity") == "error"]
    cards = [
        ("Runs", len(rows)),
        ("Measured runs", len(measured)),
        ("Campaigns", len(campaigns)),
        ("Scenarios", len(scenarios)),
        ("Variants", len(variants)),
        ("Quality findings", len(quality)),
        ("Errors", len(errors)),
    ]
    return "".join(
        f'<div class="card"><div class="value">{escape(str(value))}</div><div class="label">{escape(label)}</div></div>'
        for label, value in cards
    )


def markdown_table(rows: list[dict[str, Any]]) -> list[str]:
    if not rows:
        return ["_No data._"]
    columns = list(rows[0].keys())
    lines = [
        "| " + " | ".join(columns) + " |",
        "| " + " | ".join("---" for _ in columns) + " |",
    ]
    for row in rows:
        lines.append("| " + " | ".join(markdown_cell(row.get(column)) for column in columns) + " |")
    return lines


def html_table(rows: list[dict[str, Any]]) -> str:
    if not rows:
        return "<p>No data.</p>"
    columns = list(rows[0].keys())
    header = "".join(f"<th>{escape(column)}</th>" for column in columns)
    body = []
    for row in rows:
        body.append("<tr>" + "".join(f"<td>{escape(format_cell(row.get(column)))}</td>" for column in columns) + "</tr>")
    return f"<table><thead><tr>{header}</tr></thead><tbody>{''.join(body)}</tbody></table>"


def write_csv(path: Path, rows: list[dict[str, Any]]) -> None:
    if not rows:
        path.write_text("", encoding="utf-8")
        return

    columns: list[str] = []
    for row in rows:
        for key in row.keys():
            if key not in columns:
                columns.append(key)

    with path.open("w", encoding="utf-8", newline="") as output:
        writer = csv.DictWriter(output, fieldnames=columns, lineterminator="\n")
        writer.writeheader()
        for row in rows:
            writer.writerow({column: csv_value(row.get(column)) for column in columns})


def load_json(path: Path) -> Any:
    with path.open("r", encoding="utf-8") as handle:
        return json.load(handle)


def load_optional_json(path: Path) -> Any:
    if not path.exists():
        return {}
    return load_json(path)


def nested(data: Any, *keys: str) -> Any:
    value = data
    for key in keys:
        if not isinstance(value, dict):
            return None
        value = value.get(key)
    return value


def to_float(value: Any) -> float | None:
    if value is None or value == "":
        return None
    try:
        result = float(value)
    except (TypeError, ValueError):
        return None
    if math.isnan(result) or math.isinf(result):
        return None
    return result


def kb_to_mb(value: Any) -> float | None:
    number = to_float(value)
    if number is None:
        return None
    return number / 1024


def percentage(value: Any) -> float | None:
    number = to_float(value)
    if number is None:
        return None
    return number * 100


def numeric_values(values: Any) -> list[float]:
    result = []
    for value in values:
        number = to_float(value)
        if number is not None:
            result.append(number)
    return result


def partial_ok(row: dict[str, Any]) -> bool:
    if row.get("scenario") == "scenario-07-virtual-thread-pinning":
        if row.get("pinning_summary_status") != "ok":
            return False
        if not row.get("pinning_jfr_artifacts_ok"):
            return False
        if row.get("pinning_virtual_thread_pinned_events") is None:
            return False
        failures = row.get("pinning_failures")
        if failures is None or failures > 0:
            return False

    fail_rate = row.get("fail_rate_pct")
    checks = row.get("checks_pass_pct")
    if fail_rate is not None and fail_rate > 0.1:
        return False
    if checks is not None and checks < 99.0:
        return False
    if row.get("container_oom_killed") is True:
        return False
    if row.get("scenario") != "scenario-01-startup" and row.get("container_exit_code") not in (None, 0):
        return False
    return True


def is_relative_to(path: Path, parent: Path) -> bool:
    try:
        path.relative_to(parent)
        return True
    except ValueError:
        return False


def variant_sort_key(variant: str) -> tuple[int, str]:
    try:
        return (VARIANT_ORDER.index(variant), variant)
    except ValueError:
        return (len(VARIANT_ORDER), variant)


def summary_sort_key(row: dict[str, Any]) -> tuple[Any, ...]:
    return (
        str(row.get("campaign_kind")),
        bool(row.get("calibration")),
        str(row.get("campaign_id", "")),
        str(row.get("scenario")),
        variant_sort_key(str(row.get("variant"))),
    )


def short_sha(commit: str) -> str:
    return commit[:12]


def short_label(value: str, max_length: int) -> str:
    if len(value) <= max_length:
        return value
    return value[: max_length - 1] + "…"


def slugify(value: str) -> str:
    result = []
    previous_dash = False
    for char in value.lower():
        if char.isalnum():
            result.append(char)
            previous_dash = False
        elif not previous_dash:
            result.append("-")
            previous_dash = True
    return "".join(result).strip("-")


def format_number(value: Any) -> str:
    number = to_float(value)
    if number is None:
        return ""
    if abs(number) >= 1000:
        return f"{number:.0f}"
    if abs(number) >= 100:
        return f"{number:.1f}"
    if abs(number) >= 10:
        return f"{number:.2f}"
    return f"{number:.3f}"


def format_cell(value: Any) -> str:
    if value is None:
        return ""
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, float):
        return format_number(value)
    return str(value)


def markdown_cell(value: Any) -> str:
    text = format_cell(value)
    return text.replace("|", "\\|").replace("\n", " ")


def csv_value(value: Any) -> Any:
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, float):
        return f"{value:.6f}"
    if value is None:
        return ""
    return value


def escape(value: Any) -> str:
    return html.escape(str(value), quote=True)


def svg_header(width: int, height: int) -> str:
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">
<style>
  .title {{ font: 700 22px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; fill: #0f172a; }}
  .subtitle {{ font: 14px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; fill: #64748b; }}
  .label {{ font: 13px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; fill: #334155; }}
  .value {{ font: 12px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; fill: #0f172a; }}
  .axis {{ font: 11px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; fill: #64748b; }}
  .hint {{ font: 12px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; fill: #64748b; }}
  .grid {{ stroke: #cbd5e1; stroke-width: 1; }}
  .bar-bg {{ fill: #e2e8f0; }}
</style>
<rect width="{width}" height="{height}" fill="#ffffff" />"""


if __name__ == "__main__":
    raise SystemExit(main())
