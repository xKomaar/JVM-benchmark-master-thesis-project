import http from "k6/http";
import { check } from "k6";

const targetBaseUrl = __ENV.TARGET_BASE_URL || "http://localhost:8080";
const productId = __ENV.PRODUCT_ID || "P123";
const delayMs = Number(__ENV.DELAY_MS || 0);
const failRate = Number(__ENV.FAIL_RATE || 0);
const timeoutMs = Number(__ENV.TIMEOUT_MS || 3000);
const warmupSeconds = Number(__ENV.WARMUP_SECONDS || 15);
const testSeconds = Number(__ENV.TEST_SECONDS || 60);
const warmupVus = Number(__ENV.WARMUP_VUS || 5);
const measureVus = Number(__ENV.VUS || 50);

export const options = {
  scenarios: buildScenarios(),
  thresholds: {
    checks: ["rate==1"],
    http_req_failed: ["rate==0"],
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
  requestOfferAggregate();
}

export function measure() {
  requestOfferAggregate();
}

function requestOfferAggregate() {
  const url = `${targetBaseUrl}/offers/aggregate` +
    `?productId=${productId}` +
    `&delayMs=${delayMs}` +
    `&failRate=${failRate}` +
    `&timeoutMs=${timeoutMs}`;

  const response = http.get(url);
  let body = null;

  try {
    body = response.json();
  } catch (error) {
    body = null;
  }

  check(response, {
    "status is 200": (res) => res.status === 200,
    "partial failure is false": () => body !== null && body.partialFailure === false,
    "failed services is empty": () => body !== null && Array.isArray(body.failedServices) && body.failedServices.length === 0,
    "pricing payload present": () => body !== null && body.pricing !== undefined && body.pricing !== null,
    "inventory payload present": () => body !== null && body.inventory !== undefined && body.inventory !== null,
    "shipping payload present": () => body !== null && body.shipping !== undefined && body.shipping !== null,
    "recommendations payload present": () => body !== null && body.recommendations !== undefined && body.recommendations !== null,
  });
}
