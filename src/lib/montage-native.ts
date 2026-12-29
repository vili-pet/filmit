import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";
import { Directory, Filesystem } from "@capacitor/filesystem";
import { blobToBase64, videoExtension } from "./share";
import type { Clip } from "./types";

const ENCODE_INPUT_DIR = "filmit-encode-in";
const OUTPUT_WIDTH = 720;
const OUTPUT_HEIGHT = 1280;

export class MontageCancelledError extends Error {
  constructor(message = "Koosteen luonti peruutettiin.") {
    super(message);
    this.name = "MontageCancelledError";
  }
}

export type NativeMontageResult = {
  filePath: string;
  uri: string;
  sizeBytes: number;
  mimeType: string;
};

type FilmitMontagePlugin = {
  encodeMontage(options: {
    inputPaths: string[];
    outputFileName: string;
    width: number;
    height: number;
  }): Promise<NativeMontageResult>;
  cancelMontage(): Promise<void>;
  deleteMontageFile(options: { filePath: string }): Promise<{ deleted: boolean }>;
  getMontageFileUri(options: { filePath: string }): Promise<{ exists: boolean; uri: string | null }>;
  addListener(
    eventName: "montageProgress",
    listenerFunc: (event: { progress: number }) => void,
  ): Promise<PluginListenerHandle>;
};

const FilmitMontage = registerPlugin<FilmitMontagePlugin>("FilmitMontage");

async function clearEncodeInputDir(): Promise<void> {
  await Filesystem.rmdir({
    path: ENCODE_INPUT_DIR,
    directory: Directory.Cache,
    recursive: true,
  }).catch(() => undefined);
}

/**
 * Stages clips from IndexedDB into the app cache one at a time, encodes them
 * via Android Media3 Transformer into private `files/montages/<id>.mp4`, and
 * always cleans up the staged input clips afterwards.
 */
export async function encodeNativeMontage(
  clips: Clip[],
  montageId: string,
  onProgress?: (ratio: number) => void,
): Promise<NativeMontageResult> {
  if (!Capacitor.isNativePlatform()) {
    throw new Error("Natiivi koostekoodaus on käytettävissä vain Android-sovelluksessa.");
  }
  const usable = clips.filter((clip) => clip.blob.size > 0 && clip.mimeType.startsWith("video/"));
  if (usable.length === 0) {
    throw new Error("Ei koodattavia videotiedostoja.");
  }

  let listenerHandle: PluginListenerHandle | null = null;
  await clearEncodeInputDir();
  try {
    const inputPaths: string[] = [];
    for (const [index, clip] of usable.entries()) {
      const base64 = await blobToBase64(clip.blob);
      const ext = videoExtension(clip.mimeType);
      const padded = String(index).padStart(4, "0");
      const written = await Filesystem.writeFile({
        path: `${ENCODE_INPUT_DIR}/clip-${padded}.${ext}`,
        data: base64,
        directory: Directory.Cache,
        recursive: true,
      });
      inputPaths.push(written.uri);
      onProgress?.(((index + 1) / usable.length) * 0.15);
    }

    listenerHandle = await FilmitMontage.addListener("montageProgress", (event) => {
      const mapped = 0.15 + Math.min(1, Math.max(0, event.progress)) * 0.85;
      onProgress?.(mapped);
    });

    const result = await FilmitMontage.encodeMontage({
      inputPaths,
      outputFileName: `${montageId}.mp4`,
      width: OUTPUT_WIDTH,
      height: OUTPUT_HEIGHT,
    });
    onProgress?.(1);
    return result;
  } catch (error) {
    const code = (error as { code?: string } | null)?.code;
    const message = error instanceof Error ? error.message : String(error ?? "");
    if (code === "CANCELLED" || message.toLowerCase().includes("peruutettiin")) {
      throw new MontageCancelledError();
    }
    throw error;
  } finally {
    if (listenerHandle) {
      await listenerHandle.remove().catch(() => undefined);
    }
    await clearEncodeInputDir();
  }
}

export async function cancelNativeMontage(): Promise<void> {
  if (!Capacitor.isNativePlatform()) return;
  await FilmitMontage.cancelMontage().catch(() => undefined);
}

export async function deleteNativeMontageFile(filePath: string): Promise<boolean> {
  if (!Capacitor.isNativePlatform()) return false;
  const result = await FilmitMontage.deleteMontageFile({ filePath }).catch(() => ({
    deleted: false,
  }));
  return result.deleted;
}

export async function resolveNativeMontageUri(filePath: string): Promise<string | null> {
  if (!Capacitor.isNativePlatform()) return null;
  const result = await FilmitMontage.getMontageFileUri({ filePath }).catch(() => ({
    exists: false,
    uri: null,
  }));
  return result.exists ? result.uri : null;
}
