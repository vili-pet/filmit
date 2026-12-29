import { MIN_GEOFENCE_RADIUS_M } from "./types";

/**
 * Tracking schedule helpers. Pure functions shared by the web fallback,
 * native geofence mirror, and unit tests.
 */

/** Minutes-of-day for "HH:MM", clamped into 00:00–23:59. Invalid input → 00:00. */
export function parseClock(value: string): number {
  const [rawHours, rawMinutes] = value.split(":");
  const hours = Number(rawHours);
  const minutes = Number(rawMinutes);
  if (!Number.isFinite(hours) || !Number.isFinite(minutes)) return 0;
  const clampedHours = Math.min(23, Math.max(0, Math.trunc(hours)));
  const clampedMinutes = Math.min(59, Math.max(0, Math.trunc(minutes)));
  return clampedHours * 60 + clampedMinutes;
}

/**
 * True when `now` falls inside [start, end). A window that wraps midnight
 * (e.g. 22:00–06:00) counts as active late evening and early morning.
 * Equal start and end is treated as "always active" so a mis-edited
 * schedule can never silently disable tracking.
 */
export function isWithinActiveHours(now: Date, start: string, end: string): boolean {
  const startMinute = parseClock(start);
  const endMinute = parseClock(end);
  const nowMinute = now.getHours() * 60 + now.getMinutes();
  if (startMinute === endMinute) return true;
  if (startMinute < endMinute) return nowMinute >= startMinute && nowMinute < endMinute;
  return nowMinute >= startMinute || nowMinute < endMinute;
}

/**
 * True while a place is still inside its per-place cooldown window.
 */
export function isCooldownActive(
  nowMs: number,
  lastNotifiedMs: number | null,
  cooldownHours: number,
): boolean {
  if (lastNotifiedMs === null || lastNotifiedMs <= 0 || cooldownHours <= 0) return false;
  return nowMs - lastNotifiedMs < cooldownHours * 3_600_000;
}

/**
 * Clamps a geofence radius to at least the Android-recommended 100 m minimum.
 */
export function clampGeofenceRadius(radiusM: number): number {
  if (!Number.isFinite(radiusM) || radiusM < MIN_GEOFENCE_RADIUS_M) {
    return MIN_GEOFENCE_RADIUS_M;
  }
  return Math.round(radiusM);
}
