import { Capacitor } from "@capacitor/core";
import { Geolocation } from "@capacitor/geolocation";
import {
  openNativeLocationSettings,
  syncGeofenceConfig,
  type NativeSyncResult,
} from "./geofence-native";
import { isWithinActiveHours } from "./schedule";
import type { Coord, Place, Settings } from "./types";

export type TrackingState = "active" | "disabled" | "paused" | "outside-active-hours";

/** Pure decision shared by the web watcher and the settings UI. */
export function trackingDecision(settings: Settings, now: Date): TrackingState {
  if (!settings.geofenceEnabled || settings.demoLocationMode) return "disabled";
  if (settings.trackingPaused) return "paused";
  if (!isWithinActiveHours(now, settings.activeStart, settings.activeEnd)) {
    return "outside-active-hours";
  }
  return "active";
}

/** Syncs places and schedule into Android's OS-level GeofencingClient. */
export async function syncNativeTracking(
  settings: Settings,
  places: Place[],
): Promise<NativeSyncResult | null> {
  return syncGeofenceConfig(settings, places);
}

/**
 * Fetches a single on-demand location fix (used when opening capture manually)
 * without keeping GPS or a foreground service alive in the background.
 */
export async function getSingleLocationFix(): Promise<Coord | null> {
  if (Capacitor.isNativePlatform()) {
    try {
      const position = await Geolocation.getCurrentPosition({
        enableHighAccuracy: false,
        timeout: 5_000,
        maximumAge: 120_000,
      });
      return { lat: position.coords.latitude, lng: position.coords.longitude };
    } catch {
      return null;
    }
  }
  if (typeof navigator === "undefined" || !navigator.geolocation) return null;
  return new Promise((resolve) => {
    navigator.geolocation.getCurrentPosition(
      (position) => resolve({ lat: position.coords.latitude, lng: position.coords.longitude }),
      () => resolve(null),
      { enableHighAccuracy: false, timeout: 5_000, maximumAge: 120_000 },
    );
  });
}

export type TrackingHandlers = {
  onCoord: (coord: Coord) => void;
  onAutoStop: (state: Exclude<TrackingState, "active">) => void;
  onError: (message: string) => void;
};

export type TrackingController = {
  /** Starts or stops the browser watcher so it matches `settings`. */
  apply: (settings: Settings) => Promise<void>;
  /** Idempotent; safe to call from inside the position callback. */
  stop: () => Promise<void>;
};

/** Web-only fallback watcher for browser development/testing. */
export function createTrackingController(handlers: TrackingHandlers): TrackingController {
  let settings: Settings | null = null;
  let stopWebWatcher: (() => void) | null = null;

  async function stop(): Promise<void> {
    const web = stopWebWatcher;
    stopWebWatcher = null;
    if (web) web();
  }

  function handleFix(coord: Coord): void {
    const current = settings;
    if (!current) return;
    const decision = trackingDecision(current, new Date());
    if (decision !== "active") {
      void stop();
      handlers.onAutoStop(decision);
      return;
    }
    handlers.onCoord(coord);
  }

  async function apply(next: Settings): Promise<void> {
    settings = next;
    if (Capacitor.isNativePlatform()) {
      await stop();
      return;
    }
    if (trackingDecision(next, new Date()) !== "active") {
      await stop();
      return;
    }
    if (stopWebWatcher || typeof navigator === "undefined" || !navigator.geolocation) return;

    const watchId = navigator.geolocation.watchPosition(
      (position) => {
        handleFix({ lat: position.coords.latitude, lng: position.coords.longitude });
      },
      () => handlers.onError("Sijaintia ei saatu. Käytä demopaikannusta testaukseen."),
      { enableHighAccuracy: false, maximumAge: 15_000, timeout: 12_000 },
    );
    stopWebWatcher = () => navigator.geolocation.clearWatch(watchId);
  }

  return { apply, stop };
}

/** Opens Android's app settings so the user can grant "Allow all the time". */
export async function openLocationSettings(): Promise<void> {
  await openNativeLocationSettings();
}
