import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";
import type { Place, Settings } from "./types";
import { clampGeofenceRadius } from "./schedule";

export type NativePermissionState = "granted" | "denied";

export type NativeGeofencePermissions = {
  fine: NativePermissionState;
  background: NativePermissionState;
  notifications: NativePermissionState;
};

export type NativeSyncResult = NativeGeofencePermissions & {
  registeredCount: number;
};

export type ArrivalTapPayload = {
  placeId?: string | null;
  placeName?: string | null;
  lat?: number;
  lng?: number;
  tappedAt: number;
};

type FilmitGeofencePlugin = {
  syncConfig(options: {
    enabled: boolean;
    paused: boolean;
    activeStart: string;
    activeEnd: string;
    dwellMinutes: number;
    cooldownHours: number;
    places: Array<{ id: string; name: string; lat: number; lng: number; radiusM: number }>;
  }): Promise<NativeSyncResult>;
  getPermissionStatus(): Promise<NativeGeofencePermissions>;
  requestPermissions(): Promise<NativeGeofencePermissions>;
  openLocationSettings(): Promise<void>;
  consumePendingArrival(): Promise<{ arrival: ArrivalTapPayload | null }>;
  addListener(
    eventName: "geofenceArrivalTap",
    listenerFunc: (event: ArrivalTapPayload) => void,
  ): Promise<PluginListenerHandle>;
};

const FilmitGeofence = registerPlugin<FilmitGeofencePlugin>("FilmitGeofence");

export async function syncGeofenceConfig(
  settings: Settings,
  places: Place[],
): Promise<NativeSyncResult | null> {
  if (!Capacitor.isNativePlatform()) return null;
  return FilmitGeofence.syncConfig({
    enabled: settings.geofenceEnabled && !settings.demoLocationMode,
    paused: settings.trackingPaused,
    activeStart: settings.activeStart,
    activeEnd: settings.activeEnd,
    dwellMinutes: settings.dwellMinutes,
    cooldownHours: settings.cooldownHours,
    places: places.map((place) => ({
      id: place.id,
      name: place.name,
      lat: place.lat,
      lng: place.lng,
      radiusM: clampGeofenceRadius(place.radiusM),
    })),
  });
}

export async function getNativeGeofencePermissions(): Promise<NativeGeofencePermissions | null> {
  if (!Capacitor.isNativePlatform()) return null;
  return FilmitGeofence.getPermissionStatus();
}

export async function requestNativeGeofencePermissions(): Promise<NativeGeofencePermissions | null> {
  if (!Capacitor.isNativePlatform()) return null;
  return FilmitGeofence.requestPermissions();
}

export async function openNativeLocationSettings(): Promise<void> {
  if (!Capacitor.isNativePlatform()) return;
  await FilmitGeofence.openLocationSettings().catch(() => undefined);
}

export async function consumePendingArrival(): Promise<ArrivalTapPayload | null> {
  if (!Capacitor.isNativePlatform()) return null;
  const result = await FilmitGeofence.consumePendingArrival().catch(() => ({ arrival: null }));
  return result.arrival ?? null;
}

export async function onArrivalTap(
  listener: (event: ArrivalTapPayload) => void,
): Promise<(() => void) | null> {
  if (!Capacitor.isNativePlatform()) return null;
  const handle = await FilmitGeofence.addListener("geofenceArrivalTap", listener);
  return () => {
    void handle.remove();
  };
}
