import http from "k6/http";
import { check } from "k6";

const targetBaseUrl = __ENV.TARGET_BASE_URL || "http://localhost:8080";
const payloadSizeKb = Number(__ENV.PAYLOAD_SIZE_KB || 64);
const iterations = Number(__ENV.ITERATIONS || 5000);
const warmupSeconds = Number(__ENV.WARMUP_SECONDS || 15);
const testSeconds = Number(__ENV.TEST_SECONDS || 60);
const warmupVus = Number(__ENV.WARMUP_VUS || 1);
const measureVus = Number(__ENV.VUS || 1);
const timeoutMs = Number(__ENV.TIMEOUT_MS || 30000);

const body = JSON.stringify({
  algorithm: "SHA-256",
  payloadSizeKb,
  iterations,
});

const params = {
  headers: {
    "Content-Type": "application/json",
  },
  timeout: `${timeoutMs}ms`,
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
  requestHashCompute();
}

export function measure() {
  requestHashCompute();
}

function requestHashCompute() {
  const response = http.post(`${targetBaseUrl}/compute/hash`, body, params);
  const parsed = tryParseJson(response);

  check(response, {
    "status is 200": (res) => res.status === 200,
    "digest exists": () =>
      parsed !== null &&
      typeof parsed.digestHex === "string" &&
      parsed.digestHex.length > 0,
  });
}

function tryParseJson(response) {
  if (response.status !== 200 || !response.body) {
    return null;
  }

  try {
    return JSON.parse(response.body);
  } catch (error) {
    return null;
  }
}
