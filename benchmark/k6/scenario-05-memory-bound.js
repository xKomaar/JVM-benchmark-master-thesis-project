import http from "k6/http";
import { check } from "k6";

const targetBaseUrl = __ENV.TARGET_BASE_URL || "http://localhost:8080";
const topN = Number(__ENV.TOP_N || 10);
const recordsCount = Number(__ENV.RECORDS || 2000);
const warmupSeconds = Number(__ENV.WARMUP_SECONDS || 15);
const testSeconds = Number(__ENV.TEST_SECONDS || 60);
const warmupVus = Number(__ENV.WARMUP_VUS || 2);
const measureVus = Number(__ENV.VUS || 10);

const body = JSON.stringify({
  topN,
  records: buildRecords(recordsCount),
});

const params = {
  headers: {
    "Content-Type": "application/json",
  },
};

export const options = {
  scenarios: buildScenarios(),
  thresholds: {
    checks: ["rate>0.99"],
    http_req_failed: ["rate<0.01"],
  },
};

function buildScenarios() {
  const scenarios = {};

  if (warmupSeconds > 0 && warmupVus > 0) {
    scenarios.warmup = {
      executor: "constant-vus",
      vus: warmupVus,
      duration: `${warmupSeconds}s`,
      exec: "warmup",
    };
  }

  scenarios.measure = {
    executor: "constant-vus",
    vus: measureVus,
    duration: `${testSeconds}s`,
    exec: "measure",
  };

  if (scenarios.warmup !== undefined) {
    scenarios.measure.startTime = `${warmupSeconds}s`;
  }

  return scenarios;
}

export function warmup() {
  requestMemoryTransform();
}

export function measure() {
  requestMemoryTransform();
}

function requestMemoryTransform() {
  const response = http.post(`${targetBaseUrl}/memory/transform`, body, params);
  check(response, {
    "status is 200": (res) => res.status === 200,
    "has inputRecords": (res) => JSON.parse(res.body).inputRecords === recordsCount,
  });
}

function buildRecords(count) {
  const records = [];
  for (let i = 1; i <= count; i += 1) {
    records.push({
      id: i,
      category: i % 2 === 0 ? "BOOKS" : "TOYS",
      region: i % 3 === 0 ? "EU" : "US",
      amount: Number((10 + (i % 100) + (i % 100) / 100).toFixed(2)),
      quantity: (i % 5) + 1,
      active: i % 7 !== 0,
      eventTime: `2026-03-${String((i % 28) + 1).padStart(2, "0")}T10:15:30Z`,
      tags: ["promo", "online"],
      attributes: {
        channel: "mobile",
        priority: "high",
      },
    });
  }
  return records;
}
