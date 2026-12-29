import { describe, expect, it } from "vitest";
import {
  clampGeofenceRadius,
  isCooldownActive,
  isWithinActiveHours,
  parseClock,
} from "./schedule";

function at(hour: number, minute: number): Date {
  const date = new Date();
  date.setHours(hour, minute, 0, 0);
  return date;
}

describe("parseClock", () => {
  it("parses HH:MM into minutes of day", () => {
    expect(parseClock("08:30")).toBe(510);
    expect(parseClock("22:00")).toBe(1320);
  });

  it("falls back to 00:00 on malformed input and clamps out-of-range values", () => {
    expect(parseClock("oops")).toBe(0);
    expect(parseClock("25:70")).toBe(23 * 60 + 59);
  });
});

describe("isWithinActiveHours", () => {
  it("accepts times inside a normal window", () => {
    expect(isWithinActiveHours(at(9, 0), "08:00", "22:00")).toBe(true);
    expect(isWithinActiveHours(at(21, 59), "08:00", "22:00")).toBe(true);
  });

  it("rejects times at the boundaries of a normal window", () => {
    expect(isWithinActiveHours(at(7, 59), "08:00", "22:00")).toBe(false);
    expect(isWithinActiveHours(at(22, 0), "08:00", "22:00")).toBe(false);
  });

  it("supports windows that wrap midnight", () => {
    expect(isWithinActiveHours(at(23, 30), "22:00", "06:00")).toBe(true);
    expect(isWithinActiveHours(at(5, 59), "22:00", "06:00")).toBe(true);
    expect(isWithinActiveHours(at(6, 0), "22:00", "06:00")).toBe(false);
    expect(isWithinActiveHours(at(21, 59), "22:00", "06:00")).toBe(false);
  });

  it("treats equal start and end as always active", () => {
    expect(isWithinActiveHours(at(3, 15), "08:00", "08:00")).toBe(true);
    expect(isWithinActiveHours(at(23, 45), "08:00", "08:00")).toBe(true);
  });
});

describe("isCooldownActive", () => {
  const hour = 3_600_000;

  it("is inactive when never notified or cooldown disabled", () => {
    expect(isCooldownActive(10 * hour, null, 4)).toBe(false);
    expect(isCooldownActive(10 * hour, 0, 4)).toBe(false);
    expect(isCooldownActive(10 * hour, 9 * hour, 0)).toBe(false);
  });

  it("blocks notifications until the full cooldown elapses", () => {
    expect(isCooldownActive(10 * hour, 7 * hour, 4)).toBe(true);
    expect(isCooldownActive(11 * hour, 7 * hour, 4)).toBe(false);
    expect(isCooldownActive(12 * hour, 7 * hour, 4)).toBe(false);
  });
});

describe("clampGeofenceRadius", () => {
  it("enforces a 100 m minimum radius for Android geofencing", () => {
    expect(clampGeofenceRadius(30)).toBe(100);
    expect(clampGeofenceRadius(99.9)).toBe(100);
    expect(clampGeofenceRadius(Number.NaN)).toBe(100);
    expect(clampGeofenceRadius(150)).toBe(150);
    expect(clampGeofenceRadius(125.6)).toBe(126);
  });
});
