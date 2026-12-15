import http from "k6/http";
import { check } from "k6";

const targetBaseUrl = __ENV.TARGET_BASE_URL || "http://localhost:8080";
const accountId = Number(__ENV.ACCOUNT_ID || 1);
const delayMs = Number(__ENV.DELAY_MS || 0);
const warmupSeconds = Number(__ENV.WARMUP_SECONDS || 15);
const testSeconds = Number(__ENV.TEST_SECONDS || 60);
const warmupVus = Number(__ENV.WARMUP_VUS || 5);
const measureVus = Number(__ENV.VUS || 30);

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
  requestAccountSummary();
}

export function measure() {
  requestAccountSummary();
}

function requestAccountSummary() {
  const response = http.get(
    `${targetBaseUrl}/accounts/${accountId}/summary?delayMs=${delayMs}`
  );

  check(response, {
    "status is 200": (res) => res.status === 200,
    "has accountId": (res) => JSON.parse(res.body).accountId === accountId,
  });
}
