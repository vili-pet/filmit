import { useCallback, useEffect, useState } from "react";
import { App } from "@capacitor/app";
import { usePermissions } from "../hooks/usePermissions";
import { DEMO_OUTSIDE, DEMO_PLACES } from "../lib/geofence";
import {
  getNativeGeofencePermissions,
  requestNativeGeofencePermissions,
  type NativeGeofencePermissions,
} from "../lib/geofence-native";
import { createId } from "../lib/id";
import { ACHIEVEMENTS } from "../lib/achievements";
import { clampGeofenceRadius } from "../lib/schedule";
import { openLocationSettings } from "../lib/tracking";
import { isNativePlatform } from "../lib/native";
import { useApp, useProgress } from "../hooks/useApp";
import {
  COOLDOWN_HOUR_OPTIONS,
  DWELL_MINUTE_OPTIONS,
  MIN_GEOFENCE_RADIUS_M,
  type Place,
} from "../lib/types";

export function SettingsView() {
  const {
    settings,
    updateSettings,
    toggleDemoData,
    places,
    upsertPlace,
    removePlace,
    resetDemoPlaces,
    setMockedLocation,
    achievements,
    currentPlace,
  } = useApp();
  const { streak, progress } = useProgress();
  const { camera, location, support } = usePermissions();
  const [nativePerms, setNativePerms] = useState<NativeGeofencePermissions | null>(null);
  const [draftName, setDraftName] = useState("");
  const [draftRadius, setDraftRadius] = useState(120);
  const native = isNativePlatform();

  const refreshNativePermissions = useCallback(async () => {
    if (!native) return;
    const status = await getNativeGeofencePermissions().catch(() => null);
    if (status) setNativePerms(status);
  }, [native]);

  useEffect(() => {
    if (!native) return undefined;
    void refreshNativePermissions();
    const onVisibility = () => {
      if (document.visibilityState === "visible") {
        void refreshNativePermissions();
      }
    };
    document.addEventListener("visibilitychange", onVisibility);
    const appStateHandle = App.addListener("appStateChange", (state) => {
      if (state.isActive) {
        void refreshNativePermissions();
      }
    });
    return () => {
      document.removeEventListener("visibilitychange", onVisibility);
      void appStateHandle.then((listener) => listener.remove());
    };
  }, [native, refreshNativePermissions]);

  const requestMissingPermissions = async () => {
    const updated = await requestNativeGeofencePermissions().catch(() => null);
    if (updated) setNativePerms(updated);
  };

  const saveCurrentAsPlace = async () => {
    const coord = settings.mockedLocation;
    if (!coord || !draftName.trim()) return;
    const place: Place = {
      id: createId("place"),
      name: draftName.trim(),
      lat: coord.lat,
      lng: coord.lng,
      radiusM: clampGeofenceRadius(draftRadius),
      kind: "custom",
    };
    await upsertPlace(place);
    setDraftName("");
  };

  const missingForegroundOrNotify =
    nativePerms && (nativePerms.fine !== "granted" || nativePerms.notifications !== "granted");

  return (
    <section className="view settings-view">
      <header className="view-header">
        <p className="kicker">Profiili</p>
        <h1>Asetukset</h1>
        <p className="lede">Yksityinen, mainokseton päiväkirja. Kaikki data pysyy laitteellasi.</p>
        <div className="stat-row">
          <span className="chip">{streak.current} pv putki</span>
          <span className="chip">{progress.xp} XP</span>
          <span className="chip">Taso {progress.level}</span>
        </div>
        <div
          className="xp-bar"
          aria-label={`Tason edistyminen ${progress.xpIntoLevel} / ${progress.xpForLevel}`}
        >
          <span style={{ width: `${progress.xpIntoLevel}%` }} />
        </div>
      </header>

      <section className="card">
        <h2>Saavutukset</h2>
        <ul className="achievement-list">
          {ACHIEVEMENTS.map((item) => {
            const unlocked = achievements.some((entry) => entry.id === item.id);
            return (
              <li key={item.id} className={unlocked ? "is-on" : undefined}>
                <strong>{item.title}</strong>
                <span>{item.description}</span>
                <em>{unlocked ? "Avattu" : "Lukittu"}</em>
              </li>
            );
          })}
        </ul>
      </section>

      <section className="card">
        <h2>Ulkoasu</h2>
        <fieldset className="segment">
          <legend className="sr-only">Teema</legend>
          {(["system", "light", "dark"] as const).map((theme) => (
            <button
              key={theme}
              type="button"
              className={settings.theme === theme ? "is-active" : undefined}
              onClick={() => void updateSettings({ theme })}
            >
              {theme === "system" ? "Järjestelmä" : theme === "light" ? "Vaalea" : "Tumma"}
            </button>
          ))}
        </fieldset>
      </section>

      <section className="card">
        <h2>Demodata</h2>
        <p>Näytä valmiit demofilmit käyttämättä kameraa tai sijaintia.</p>
        <button
          type="button"
          className="btn btn-primary"
          onClick={() => void toggleDemoData(!settings.demoDataEnabled)}
        >
          {settings.demoDataEnabled ? "Poista demodata" : "Ota demodata käyttöön"}
        </button>
      </section>

      <section className="card">
        <h2>Sijainti ja geofencing</h2>
        <p>
          Android valvoo tallennettuja paikkoja käyttöjärjestelmätasolla ilman jatkuvaa
          foreground-palvelua. Herätteet hiljennetään aktiivituntien ulkopuolella ja tauolla.
        </p>
        <label className="toggle">
          <input
            type="checkbox"
            checked={settings.geofenceEnabled}
            onChange={(event) => void updateSettings({ geofenceEnabled: event.target.checked })}
          />
          <span>Paikkaseuranta (GeofencingClient)</span>
        </label>
        <label className="toggle">
          <input
            type="checkbox"
            checked={settings.trackingPaused}
            onChange={(event) => void updateSettings({ trackingPaused: event.target.checked })}
          />
          <span>Tauolla — ei herätteitä nyt</span>
        </label>

        <p className="muted">Viipymäaika ennen saapumisherätettä (dwell)</p>
        <fieldset className="segment" role="group" aria-label="Viipymäaika">
          <legend className="sr-only">Viipymäaika</legend>
          {DWELL_MINUTE_OPTIONS.map((option) => (
            <button
              key={option}
              type="button"
              className={settings.dwellMinutes === option ? "is-active" : undefined}
              onClick={() => void updateSettings({ dwellMinutes: option })}
            >
              {option} min
            </button>
          ))}
        </fieldset>

        <p className="muted">Paikkakohtainen hiljennys (cooldown)</p>
        <fieldset className="segment" role="group" aria-label="Hiljennysaika">
          <legend className="sr-only">Hiljennysaika</legend>
          {COOLDOWN_HOUR_OPTIONS.map((option) => (
            <button
              key={option}
              type="button"
              className={settings.cooldownHours === option ? "is-active" : undefined}
              onClick={() => void updateSettings({ cooldownHours: option })}
            >
              {option} h
            </button>
          ))}
        </fieldset>

        <div className="row wrap">
          <label className="field">
            <span>Aktiivinen alkaen</span>
            <input
              type="time"
              value={settings.activeStart}
              onChange={(event) => void updateSettings({ activeStart: event.target.value })}
            />
          </label>
          <label className="field">
            <span>Aktiivinen asti</span>
            <input
              type="time"
              value={settings.activeEnd}
              onChange={(event) => void updateSettings({ activeEnd: event.target.value })}
            />
          </label>
        </div>
        <p className="muted">
          Tämän ikkunan ulkopuolella saapumisilmoituksia ei lähetetä. Ikkuna voi ylittää
          keskiyön, esim. 22:00–06:00.
        </p>

        {native ? (
          <>
            <ul className="kv">
              <li>
                <span>Sijainti</span>
                <strong>{labelNativePermission(nativePerms?.fine)}</strong>
              </li>
              <li>
                <span>Taustasijainti (&quot;Salli aina&quot;)</span>
                <strong>{labelNativePermission(nativePerms?.background)}</strong>
              </li>
              <li>
                <span>Ilmoitukset</span>
                <strong>{labelNativePermission(nativePerms?.notifications)}</strong>
              </li>
            </ul>
            <div className="row wrap">
              {missingForegroundOrNotify ? (
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => void requestMissingPermissions()}
                >
                  Pyydä puuttuvat luvat
                </button>
              ) : null}
              <button type="button" className="btn btn-ghost" onClick={() => void openLocationSettings()}>
                Avaa Androidin lupa-asetukset
              </button>
            </div>
            <p className="muted">
              Taustaherätteet edellyttävät Androidin &quot;Salli aina&quot; -sijaintilupaa
              järjestelmäasetuksista.
            </p>
          </>
        ) : null}

        <label className="toggle">
          <input
            type="checkbox"
            checked={settings.demoLocationMode}
            onChange={(event) => void updateSettings({ demoLocationMode: event.target.checked })}
          />
          <span>Demopaikannus (testattavat siirtymät)</span>
        </label>
        <label className="toggle">
          <input
            type="checkbox"
            checked={settings.attachPlaceLabels}
            onChange={(event) => void updateSettings({ attachPlaceLabels: event.target.checked })}
          />
          <span>Liitä paikannimi uusiin filmeihin</span>
        </label>
        <label className="toggle">
          <input
            type="checkbox"
            checked={settings.showExactLocation}
            onChange={(event) => void updateSettings({ showExactLocation: event.target.checked })}
          />
          <span>Näytä tarkat koordinaatit (oletuksena pois)</span>
        </label>
        <p className="muted">
          Nyt: {currentPlace?.name ?? "ei missään tallennetussa paikassa"}
          {settings.showExactLocation && settings.mockedLocation
            ? ` · ${settings.mockedLocation.lat.toFixed(4)}, ${settings.mockedLocation.lng.toFixed(4)}`
            : ""}
        </p>
        <div className="row wrap">
          <button type="button" className="btn btn-ghost" onClick={() => void setMockedLocation(DEMO_PLACES[0])}>
            Saavu kotiin
          </button>
          <button type="button" className="btn btn-ghost" onClick={() => void setMockedLocation(DEMO_OUTSIDE)}>
            Poistu kotoa
          </button>
          <button type="button" className="btn btn-ghost" onClick={() => void setMockedLocation(DEMO_PLACES[1])}>
            Saavu kahvilaan
          </button>
          <button type="button" className="btn btn-ghost" onClick={() => void setMockedLocation(DEMO_PLACES[2])}>
            Saavu töihin
          </button>
        </div>
        <ul className="place-list">
          {places.map((place) => {
            const effectiveRadius = clampGeofenceRadius(place.radiusM);
            return (
              <li key={place.id}>
                <div>
                  <strong>{place.name}</strong>
                  <span>
                    {place.kind === "home" ? "Koti" : "Oma paikka"} · noin {place.radiusM} m
                    {place.radiusM < MIN_GEOFENCE_RADIUS_M
                      ? ` (geofence ${effectiveRadius} m)`
                      : ""}
                  </span>
                  {settings.showExactLocation ? (
                    <span className="muted">
                      {place.lat.toFixed(4)}, {place.lng.toFixed(4)}
                    </span>
                  ) : null}
                </div>
                {place.kind !== "home" ? (
                  <button type="button" className="text-btn" onClick={() => void removePlace(place.id)}>
                    Poista
                  </button>
                ) : null}
              </li>
            );
          })}
        </ul>
        <div className="row">
          <label className="field grow">
            <span>Uusi paikka (demopisteestä)</span>
            <input
              value={draftName}
              onChange={(event) => setDraftName(event.target.value)}
              placeholder="Paikan nimi"
            />
          </label>
          <label className="field">
            <span>Säde (m)</span>
            <input
              type="number"
              min={MIN_GEOFENCE_RADIUS_M}
              max={500}
              value={draftRadius}
              onChange={(event) => setDraftRadius(Number(event.target.value))}
            />
          </label>
        </div>
        <p className="muted">
          Luotettava Android-geofencing käyttää vähintään {MIN_GEOFENCE_RADIUS_M} m sädettä.
        </p>
        <div className="row">
          <button type="button" className="btn btn-ghost" onClick={() => void saveCurrentAsPlace()}>
            Tallenna paikka
          </button>
          <button type="button" className="btn btn-ghost" onClick={() => void resetDemoPlaces()}>
            Palauta esimerkkipaikat
          </button>
        </div>
      </section>

      <section className="card">
        <h2>Luvat ja yksityisyys</h2>
        <ul className="kv">
          <li>
            <span>Kamera</span>
            <strong>{labelPermission(camera, support.getUserMedia)}</strong>
          </li>
          <li>
            <span>Sijainti</span>
            <strong>
              {native
                ? labelNativePermission(nativePerms?.fine)
                : labelPermission(location, "geolocation" in navigator)}
            </strong>
          </li>
          <li>
            <span>MediaRecorder</span>
            <strong>{support.mediaRecorder ? "Tuettu" : "Ei tuettu"}</strong>
          </li>
        </ul>
        <p>
          Filmit ei lähetä videoita, sijaintia tai tunnisteita palvelimelle. Videot ja koosteet
          pysyvät sovelluksen yksityisessä tallennustilassa — ne eivät näy puhelimen galleriassa
          ja poistuvat laitteelta vain kun jaat ne.
        </p>
      </section>
    </section>
  );
}

function labelPermission(state: string, supported: boolean): string {
  if (!supported) return "Ei tuettu";
  if (state === "granted") return "Sallittu";
  if (state === "denied") return "Estetty";
  return "Ei pyydetty";
}

function labelNativePermission(state: "granted" | "denied" | undefined): string {
  if (state === "granted") return "Sallittu";
  if (state === "denied") return "Puuttuu";
  return "Tarkistetaan…";
}
