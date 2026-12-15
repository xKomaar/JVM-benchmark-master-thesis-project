import http from "k6/http";
import { check } from "k6";

const targetBaseUrl = __ENV.TARGET_BASE_URL || "http://localhost:8080";
const warmupSeconds = Number(__ENV.WARMUP_SECONDS || 15);
const testSeconds = Number(__ENV.TEST_SECONDS || 60);
const warmupVus = Number(__ENV.WARMUP_VUS || 1);
const measureVus = Number(__ENV.VUS || 5);

export const options = {
  scenarios: {
    warmup: {
      executor: "constant-vus",
      vus: warmupVus,
      duration: `${warmupSeconds}s`,
      exec: "warmup",
    },
    measure: {
      executor: "constant-vus",
      vus: measureVus,
      duration: `${testSeconds}s`,
      exec: "measure",
      startTime: `${warmupSeconds}s`,
    },
  },
  thresholds: {
    checks: ["rate>0.99"],
    http_req_failed: ["rate<0.01"],
  },
};

export function warmup() {
  requestStartupSlice();
}

export function measure() {
  requestStartupSlice();
}

function requestStartupSlice() {
  const ready = http.get(`${targetBaseUrl}/health/ready`);
  const health = http.get(`${targetBaseUrl}/actuator/health`);
  const info = http.get(`${targetBaseUrl}/actuator/info`);

  check(ready, { "ready is 200": (response) => response.status === 200 });
  check(health, { "health is 200": (response) => response.status === 200 });
  check(info, { "info is 200": (response) => response.status === 200 });
}
