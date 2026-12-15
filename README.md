Temat pracy:  
**Wpływ metod kompilacji i paradygmatów współbieżności na efektywność i wydajność aplikacji w ekosystemie JVM**


Praca dotyczy wpływu metod kompilacji oraz paradygmatów współbieżności na wydajność i efektywność aplikacji tworzonych w ekosystemie JVM. Zakres pracy obejmuje porównanie klasycznego uruchamiania aplikacji na wirtualnej maszynie Javy z kompilacją just-in-time oraz uruchamiania aplikacji w postaci obrazu natywnego przygotowanego z użyciem GraalVM Native Image. Drugą osią porównania są modele współbieżności wykorzystywane w aplikacjach serwerowych: wątki platformowe, wątki wirtualne Project Loom oraz model reaktywny oparty na programowaniu nieblokującym. Praca ma charakter eksperymentalny i porównawczy, a jej celem jest określenie, w jakich warunkach poszczególne podejścia mogą przynosić korzyści, pozostawać neutralne albo powodować dodatkowe koszty.

---

Temat pracy (ENG):  
**The impact of compilation methods and concurrency paradigms on efficiency and performance of applications in the JVM ecosystem**

This thesis examines the impact of compilation methods and concurrency paradigms on the performance and efficiency of applications developed in the JVM ecosystem. The scope of the study includes a comparison between the traditional execution of applications on the Java Virtual Machine with just-in-time compilation and execution as native images produced with GraalVM Native Image. The second comparison axis concerns concurrency models used in server-side applications: platform threads, Project Loom virtual threads, and the reactive model based on non-blocking paradigm. The thesis is experimental and comparative in nature. Its objective is to determine under which conditions each approach may provide benefits, remain neutral, or introduce additional costs.

---
Narzędzia pomocnicze do kampanii benchmarkowych:

- reset stanu scenariusza checkout przed kolejnym wariantem: `./gradlew :db-migrations:run --args='reset-checkout'`
- harness startup/cold start: `benchmark/startup/measure-startup.sh`
- harness steady-state RSS i wykorzystania CPU dla scenariuszy `02-06`: `benchmark/memory/measure-steady-state.sh`
- smoke-check wariantu przed kampanią: `benchmark/smoke/verify-variant.sh`
- statyczny strażnik nieblokującej implementacji reaktywnej: `benchmark/smoke/verify-reactive-nonblocking.sh`
- generator `run-metadata.json`: `benchmark/results/write-run-metadata.sh`
- generator raportów HTML/Markdown/CSV/SVG z katalogu `results/`: `benchmark/report/generate-report.py`
- runner pojedynczego wariantu zapisujący komplet surowych plików do `results/`: `benchmark/results/run-variant.sh`
- runner kampanii benchmarkowej oparty o `run-variant.sh`: `benchmark/results/run-campaign.sh`
- wrapper zamrożonej kampanii raw-results: `benchmark/results/run-baseline-campaign.sh`
- wrapper pełnego suite baseline+stress z kontrolami tez, JMH i pinningu: `benchmark/results/run-benchmark-suite.sh`
- wrapper kampanii DB thread-scarcity: `benchmark/results/run-db-thread-scarcity-campaign.sh`
- wrapper kampanii CPU control: `benchmark/results/run-cpu-control-campaign.sh`
- opt-in wrapper dodatkowych kontroli hipotez z zabezpieczeniami VPS: `benchmark/results/run-hypothesis-controls-campaign.sh`
- strażnik pojemności hosta przed kolejnym przebiegiem: `benchmark/results/wait-for-host-capacity.sh`
- profilowane usługi Docker Compose z limitami CPU/RAM dla benchmarkowanych aplikacji JVM i native
- rozdzielone profile Compose dla minimalnego startupu (`01` z profilem `startup`), scenariuszy `clean` bez zależności `dev` (`04/05`) oraz scenariuszy `dev` z zależnościami `postgres`/`upstream-mock` (`02/03/06`)

- Zalecanym sposobem uruchamiania benchmarków jest użycie `run-variant.sh` albo `run-campaign.sh`. Każdy run zapisuje `run-metadata.json` oraz, zależnie od scenariusza i opcji, `startup.json` albo `k6-summary.json`; scenariusze `02-06` domyślnie zapisują też `memory-summary.json` i `memory-samples.csv`, a `container-state.json` powstaje, gdy dostępny jest `docker inspect`.

---
Kluczowe parametry wykonawcze:

- `app-servlet` w profilu `platform`: bazowa pula request workerów Tomcata `server.tomcat.threads.max=20`, z jawnym override `SERVER_TOMCAT_THREADS_MAX` dla kampanii kontrolnych
- `app-servlet` w profilu `virtual`: `spring.threads.virtual.enabled=true`, co aktywuje `VirtualThreadExecutor` Tomcata
- scenariusze DB/mixed: jawna pula połączeń DB po obu stronach (`spring.datasource.hikari.maximum-pool-size=10`, `spring.r2dbc.pool.max-size=10`)
- `app-reactive`: jawnie przypięta liczba inbound I/O workerów serwera `app.reactive.server.io-worker-count=4`
- `app-reactive`: workload offload pool `app.workload.scheduler-parallelism=4` domyślnie, a dla scenariuszy `04/05` ustawiany przez runner na liczbę VU; scenariusz `04` ma domyślnie `VUS=1`, żeby izolować koszt CPU; scenariusz `01` używa profilu `startup`, który nie inicjalizuje workload schedulera ani endpointów `compute` / `memory`
- scenariusze HTTP fan-out / mixed: wspólny transport upstream po obu stronach (`JDK HttpClient`, HTTP/1.1, `app.upstream.connect-timeout-ms=3000`)
- benchmarkowy runtime JVM w Compose przypina `JAVA_TOOL_OPTIONS=-XX:+UseG1GC`; `-Xms/-Xmx` pozostają celowo nieustawione i są zapisywane w metadata jako `not-set`
- benchmarkowy runtime native zapisuje w metadata ścieżkę buildu `gradle-nativeCompile-default-config` oraz obrazy builder/runtime (`ghcr.io/graalvm/native-image-community:25`, `ubuntu:24.04`)
