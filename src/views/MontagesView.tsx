import { useEffect, useMemo, useState } from "react";
import { Capacitor } from "@capacitor/core";
import { SequencePlayer } from "../components/SequencePlayer";
import { EmptyState } from "../components/EmptyState";
import { Icon } from "../components/Icon";
import { VideoThumb } from "../components/VideoThumb";
import { useObjectUrl } from "../hooks/useObjectUrl";
import { montagePlan, selectClipsInRange, summarizeMontage, weekNumber } from "../lib/montage";
import { MontageCancelledError, resolveNativeMontageUri } from "../lib/montage-native";
import { shareVideoFile, shareVideos, videoExtension } from "../lib/share";
import {
  addDays,
  endOfMonth,
  endOfYear,
  formatMonthTitle,
  startOfMonth,
  startOfWeek,
  startOfYear,
  toDateKey,
} from "../lib/dates";
import type { DateRange, RangePreset } from "../lib/types";
import { useApp } from "../hooks/useApp";

const MIN_CLIPS = 2;

type Period = { range: DateRange; label: string; current: boolean };

function periodsFor(preset: RangePreset, now: Date): Period[] {
  if (preset === "week") {
    return Array.from({ length: 4 }, (_, index) => {
      const anchor = addDays(startOfWeek(now), -7 * index);
      const range = {
        startDateKey: toDateKey(anchor),
        endDateKey: toDateKey(addDays(anchor, 6)),
      };
      return {
        range,
        current: index === 0,
        label: index === 0 ? "Tämä viikko" : `Viikko ${weekNumber(anchor)}, ${anchor.getFullYear()}`,
      };
    });
  }
  if (preset === "month") {
    return Array.from({ length: 4 }, (_, index) => {
      const anchor = new Date(now.getFullYear(), now.getMonth() - index, 1);
      const range = {
        startDateKey: toDateKey(startOfMonth(anchor)),
        endDateKey: toDateKey(endOfMonth(anchor)),
      };
      return {
        range,
        current: index === 0,
        label:
          index === 0
            ? "Tämä kuukausi"
            : formatMonthTitle(anchor.getFullYear(), anchor.getMonth()),
      };
    });
  }
  return Array.from({ length: 2 }, (_, index) => {
    const anchor = new Date(now.getFullYear() - index, 0, 1);
    const range = {
      startDateKey: toDateKey(startOfYear(anchor)),
      endDateKey: toDateKey(endOfYear(anchor)),
    };
    return {
      range,
      current: index === 0,
      label: index === 0 ? "Tämä vuosi" : `${anchor.getFullYear()}`,
    };
  });
}

const TABS: { id: RangePreset; label: string }[] = [
  { id: "week", label: "Viikoittain" },
  { id: "month", label: "Kuukausittain" },
  { id: "year", label: "Vuosittain" },
];

export function MontagesView() {
  const { clips, montages, createMontage, cancelMontage, removeMontage } = useApp();
  const [preset, setPreset] = useState<RangePreset>("week");
  const [busy, setBusy] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [progress, setProgress] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const now = new Date();

  const periods = useMemo(() => periodsFor(preset, now), [preset]); // eslint-disable-line react-hooks/exhaustive-deps
  const currentPlan = useMemo(() => montagePlan(clips, preset, now), [clips, preset]); // eslint-disable-line react-hooks/exhaustive-deps

  const run = async () => {
    setError(null);
    setBusy(true);
    setCancelling(false);
    setProgress(0);
    try {
      await createMontage(preset, setProgress);
      setProgress(1);
    } catch (cause) {
      if (cause instanceof MontageCancelledError) {
        setError(null);
      } else {
        setError(cause instanceof Error ? cause.message : "Koosteen luonti epäonnistui.");
      }
    } finally {
      setBusy(false);
      setCancelling(false);
    }
  };

  const cancel = async () => {
    setCancelling(true);
    await cancelMontage();
  };

  return (
    <section className="view story-view">
      <header className="view-header">
        <h1>Tarinasi</h1>
        <p className="lede">Kokoa tallentamistasi filmeistä valmis MP4-kooste äänineen</p>
      </header>

      <div className="underline-tabs" role="tablist" aria-label="Koosteen jakso">
        {TABS.map((tab) => (
          <button
            key={tab.id}
            type="button"
            role="tab"
            aria-selected={preset === tab.id}
            className={preset === tab.id ? "is-active" : undefined}
            onClick={() => setPreset(tab.id)}
          >
            {tab.label}
          </button>
        ))}
      </div>

      <div className="period-track">
        {periods.map((period) => {
          const periodClips = selectClipsInRange(clips, period.range);
          const enough = periodClips.length >= MIN_CLIPS;
          const cover = periodClips[0];
          if (period.current && enough) {
            return (
              <article key={period.label} className="period-card is-ready">
                <button
                  type="button"
                  className="period-media"
                  onClick={() => void run()}
                  disabled={busy}
                >
                  <VideoThumb clip={cover} />
                  <span className="day-card-play">
                    <Icon name="play" />
                  </span>
                </button>
                <button
                  type="button"
                  className="period-create"
                  onClick={() => void run()}
                  disabled={busy}
                >
                  {busy
                    ? "Luodaan…"
                    : `Luo ${preset === "week" ? "viikko" : preset === "month" ? "kuukausi" : "vuosi"}kooste`}
                </button>
                <p className="period-label">{period.label}</p>
              </article>
            );
          }
          if (period.current) {
            return (
              <article key={period.label} className="period-card is-progress">
                <span className="period-ring">
                  <Icon name="video" />
                  <strong>
                    {periodClips.length}/{MIN_CLIPS}
                  </strong>
                </span>
                <p className="period-hint">
                  Vielä {MIN_CLIPS - periodClips.length} filmiä tarvitaan (vähintään {MIN_CLIPS})
                </p>
                <p className="period-label">{period.label}</p>
              </article>
            );
          }
          if (enough) {
            return (
              <article key={period.label} className="period-card is-locked">
                <span className="period-media">
                  <VideoThumb clip={cover} />
                  <span className="period-lock">
                    <Icon name="lock" />
                  </span>
                </span>
                <p className="period-label">{period.label}</p>
              </article>
            );
          }
          return (
            <article key={period.label} className="period-card is-empty">
              <span className="period-ring is-muted">
                <Icon name="video-off" />
              </span>
              <p className="period-title">Liian vähän filmejä</p>
              <p className="period-hint">
                Vain {periodClips.length} / {MIN_CLIPS} vaaditusta
              </p>
              <p className="period-label">{period.label}</p>
            </article>
          );
        })}
      </div>

      {busy ? (
        <div className="progress-line" role="status" aria-live="polite">
          <span style={{ width: `${Math.round(progress * 100)}%` }} />
          <div className="row wrap">
            <p>Koodataan… {Math.round(progress * 100)}%</p>
            <button
              type="button"
              className="text-btn"
              disabled={cancelling}
              onClick={() => void cancel()}
            >
              {cancelling ? "Peruutetaan…" : "Peruuta"}
            </button>
          </div>
        </div>
      ) : null}
      {error ? (
        <p className="callout danger" role="alert">
          {error}
        </p>
      ) : null}

      <h2 className="section-title">Tallennetut koosteet</h2>
      {montages.length === 0 ? (
        <EmptyState
          title="Ei tallennettuja koosteita"
          body={`Kerää vähintään ${MIN_CLIPS} filmiä jaksolle ja luo ensimmäinen koosteesi.`}
        />
      ) : (
        <ul className="montage-list">
          {montages.map((montage) => (
            <li key={montage.id} className="montage-card">
              <div className="montage-card-head">
                <h3>{montage.title}</h3>
                <div className="row">
                  <span className={montage.status === "encoded" ? "status-pill is-ok" : "status-pill"}>
                    {montage.status === "encoded" ? "MP4-kooste" : "Vain esikatselu"}
                  </span>
                  <button
                    type="button"
                    className="text-btn"
                    onClick={() => void removeMontage(montage.id)}
                  >
                    Poista
                  </button>
                </div>
              </div>
              <p className="muted">{summarizeMontage(montage)}</p>
              <MontageResult montageId={montage.id} />
            </li>
          ))}
        </ul>
      )}

      <p className="current-range muted">
        {preset === "week"
          ? `Nykyinen viikko: ${currentPlan.range.startDateKey} – ${currentPlan.range.endDateKey}`
          : `Nykyinen jakso: ${currentPlan.range.startDateKey} – ${currentPlan.range.endDateKey}`}
      </p>
    </section>
  );
}

function MontageResult({ montageId }: { montageId: string }) {
  const { montages, clips } = useApp();
  const [sharing, setSharing] = useState(false);
  const [nativeUri, setNativeUri] = useState<string | null>(null);
  const montage = montages.find((item) => item.id === montageId);
  const blobUrl = useObjectUrl(montage?.blob);
  const selected = clips
    .filter((clip) => montage?.clipIds.includes(clip.id))
    .sort((a, b) => a.createdAt - b.createdAt);

  useEffect(() => {
    let cancelled = false;
    if (!montage?.filePath) {
      setNativeUri(null);
      return undefined;
    }
    if (montage.fileUri) {
      setNativeUri(montage.fileUri);
      return undefined;
    }
    void resolveNativeMontageUri(montage.filePath).then((uri) => {
      if (!cancelled) setNativeUri(uri);
    });
    return () => {
      cancelled = true;
    };
  }, [montage?.filePath, montage?.fileUri]);

  if (!montage) return null;

  if (montage.status === "encoded" && montage.filePath && nativeUri) {
    const playableSrc = Capacitor.convertFileSrc(nativeUri);
    const share = async () => {
      setSharing(true);
      try {
        await shareVideoFile(nativeUri, `Filmit — ${montage.title}`);
      } catch (cause) {
        alert(cause instanceof Error ? cause.message : "Jakaminen epäonnistui.");
      } finally {
        setSharing(false);
      }
    };
    return (
      <div className="montage-result">
        <video src={playableSrc} controls playsInline className="montage-video" />
        <button type="button" className="text-btn" disabled={sharing} onClick={() => void share()}>
          {sharing ? "Valmistellaan…" : "Tallenna / jaa filmi"}
        </button>
      </div>
    );
  }

  if (montage.status === "encoded" && blobUrl && montage.blob && montage.mimeType) {
    const share = async () => {
      setSharing(true);
      try {
        const safeTitle = montage.title.replace(/\s+/g, "-");
        await shareVideos([
          {
            blob: montage.blob as Blob,
            name: `filmit-${safeTitle}.${videoExtension(montage.mimeType as string)}`,
          },
        ]);
      } catch (cause) {
        alert(cause instanceof Error ? cause.message : "Jakaminen epäonnistui.");
      } finally {
        setSharing(false);
      }
    };
    return (
      <div className="montage-result">
        <video src={blobUrl} controls playsInline className="montage-video" />
        <button type="button" className="text-btn" disabled={sharing} onClick={() => void share()}>
          {sharing ? "Valmistellaan…" : "Tallenna / jaa filmi"}
        </button>
      </div>
    );
  }

  return <SequencePlayer clips={selected} title="Peräkkäinen esikatselu" />;
}
