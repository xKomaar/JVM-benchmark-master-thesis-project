import http from "k6/http";
import { check, fail } from "k6";
import exec from "k6/execution";

const mode = (__ENV.MODE || "throughput").toLowerCase();
const targetBaseUrl = __ENV.TARGET_BASE_URL || "http://localhost:8080";
const defaultCustomerId = Number(__ENV.CUSTOMER_ID || 1);
const fixedCartId = Number(__ENV.CART_ID || 1001);
const cartIdStart = Number(__ENV.CART_ID_START || 1001);
const cartIdEnd = Number(__ENV.CART_ID_END || 1500);
const warmupCartIdStart = Number(__ENV.WARMUP_CART_ID_START || 1501);
const warmupCartIdEnd = Number(__ENV.WARMUP_CART_ID_END || 1600);
const currency = __ENV.CURRENCY || "PLN";
const pricingDelayMs = Number(__ENV.PRICING_DELAY_MS || 0);
const inventoryDelayMs = Number(__ENV.INVENTORY_DELAY_MS || 0);
const shippingDelayMs = Number(__ENV.SHIPPING_DELAY_MS || 0);
const pricingFailRate = Number(__ENV.PRICING_FAIL_RATE || 0);
const inventoryFailRate = Number(__ENV.INVENTORY_FAIL_RATE || 0);
const shippingFailRate = Number(__ENV.SHIPPING_FAIL_RATE || 0);
const timeoutMs = Number(__ENV.TIMEOUT_MS || 3000);

const autoCustomerForCart = parseBoolean(
  __ENV.AUTO_CUSTOMER_FOR_CART,
  mode === "throughput"
);

const throughputVus = Number(__ENV.VUS || 25);
const throughputIterations = Number(__ENV.ITERATIONS || 500);
const throughputWarmupIterations = Number(__ENV.WARMUP_ITERATIONS || 100);
const throughputWarmupVus = Number(__ENV.WARMUP_VUS || 10);
const throughputWarmupMaxDurationSeconds = Number(
  __ENV.WARMUP_MAX_DURATION_SECONDS || 30
);
const throughputMaxDurationSeconds = Number(__ENV.MAX_DURATION_SECONDS || 300);

const conflictWarmupSeconds = Number(__ENV.WARMUP_SECONDS || 15);
const conflictTestSeconds = Number(__ENV.TEST_SECONDS || 60);
const conflictWarmupVus = Number(__ENV.WARMUP_VUS || 2);
const conflictMeasureVus = Number(__ENV.VUS || 15);

if (mode !== "throughput" && mode !== "conflict") {
  throw new Error("MODE must be 'throughput' or 'conflict'");
}

const cartPoolSize = cartIdEnd - cartIdStart + 1;
const warmupCartPoolSize = warmupCartIdEnd - warmupCartIdStart + 1;
if (mode === "throughput") {
  if (cartPoolSize <= 0) {
    throw new Error("CART_ID_END must be >= CART_ID_START in throughput mode");
  }
  if (throughputIterations > cartPoolSize) {
    throw new Error(
      `ITERATIONS (${throughputIterations}) exceeds cart pool size (${cartPoolSize}). ` +
        "Increase cart range or lower ITERATIONS."
    );
  }
  if (throughputWarmupIterations > 0) {
    if (warmupCartPoolSize <= 0) {
      throw new Error(
        "WARMUP_CART_ID_END must be >= WARMUP_CART_ID_START in throughput mode"
      );
    }
    if (rangesOverlap(cartIdStart, cartIdEnd, warmupCartIdStart, warmupCartIdEnd)) {
      throw new Error(
        "Warmup cart range must not overlap the throughput measurement cart range"
      );
    }
    if (throughputWarmupIterations > warmupCartPoolSize) {
      throw new Error(
        `WARMUP_ITERATIONS (${throughputWarmupIterations}) exceeds warmup cart pool size (${warmupCartPoolSize}). ` +
          "Increase warmup cart range or lower WARMUP_ITERATIONS."
      );
    }
  }
}

const params = {
  headers: {
    "Content-Type": "application/json",
  },
};

export const options = mode === "throughput" ? throughputOptions() : conflictOptions();

export function warmup() {
  checkout("warmup");
}

export function measure() {
  checkout("measure");
}

function checkout(stage) {
  const cartId = mode === "throughput" ? nextThroughputCartId(stage) : fixedCartId;
  const customerId = autoCustomerForCart
    ? customerIdForSeededCart(cartId)
    : defaultCustomerId;

  const body = JSON.stringify({
    customerId,
    cartId,
    currency,
  });

  const url = `${targetBaseUrl}/orders/checkout` +
    `?pricingDelayMs=${pricingDelayMs}` +
    `&inventoryDelayMs=${inventoryDelayMs}` +
    `&shippingDelayMs=${shippingDelayMs}` +
    `&pricingFailRate=${pricingFailRate}` +
    `&inventoryFailRate=${inventoryFailRate}` +
    `&shippingFailRate=${shippingFailRate}` +
    `&timeoutMs=${timeoutMs}`;

  const response = http.post(url, body, params);

  if (mode === "throughput") {
    check(response, {
      "status is 201": (res) => res.status === 201,
    });

    if (response.status !== 201) {
      fail(
        `Throughput mode expected 201 but got ${response.status} for cartId=${cartId}, customerId=${customerId}`
      );
    }

    return;
  }

  check(response, {
    "status is 201 or 409": (res) => res.status === 201 || res.status === 409,
  });
}

function nextThroughputCartId(stage) {
  const start = stage === "warmup" ? warmupCartIdStart : cartIdStart;
  return start + exec.scenario.iterationInTest;
}

function customerIdForSeededCart(cartId) {
  const normalized = ((cartId - 1001) % 100 + 100) % 100;
  return normalized + 1;
}

function throughputOptions() {
  const scenarios = {};

  if (throughputWarmupIterations > 0) {
    scenarios.warmup = {
      executor: "shared-iterations",
      vus: throughputWarmupVus,
      iterations: throughputWarmupIterations,
      maxDuration: `${throughputWarmupMaxDurationSeconds}s`,
      exec: "warmup",
    };
  }

  scenarios.measure = {
    executor: "shared-iterations",
    vus: throughputVus,
    iterations: throughputIterations,
    maxDuration: `${throughputMaxDurationSeconds}s`,
    exec: "measure",
  };

  if (throughputWarmupIterations > 0) {
    scenarios.measure.startTime = `${throughputWarmupMaxDurationSeconds}s`;
  }

  return {
    scenarios,
    thresholds: {
      checks: ["rate>0.99"],
      http_req_failed: ["rate<0.01"],
    },
  };
}

function conflictOptions() {
  const scenarios = {};

  if (conflictWarmupSeconds > 0 && conflictWarmupVus > 0) {
    scenarios.warmup = {
      executor: "constant-vus",
      vus: conflictWarmupVus,
      duration: `${conflictWarmupSeconds}s`,
      exec: "warmup",
    };
  }

  scenarios.measure = {
    executor: "constant-vus",
    vus: conflictMeasureVus,
    duration: `${conflictTestSeconds}s`,
    exec: "measure",
  };

  if (scenarios.warmup !== undefined) {
    scenarios.measure.startTime = `${conflictWarmupSeconds}s`;
  }

  return {
    scenarios,
    thresholds: {
      checks: ["rate>0.99"],
      http_req_failed: ["rate<0.01"],
    },
  };
}

function rangesOverlap(firstStart, firstEnd, secondStart, secondEnd) {
  return firstStart <= secondEnd && secondStart <= firstEnd;
}

function parseBoolean(value, defaultValue) {
  if (value === undefined) {
    return defaultValue;
  }

  return value.toLowerCase() === "true";
}
