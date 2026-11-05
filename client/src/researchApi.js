import { jsonRequest } from "./api.js";

export async function researchRequest(path = "", method = "GET", body) {
  return jsonRequest(`/research/projects${path}`, {
    method,
    ...(body === undefined
      ? {}
      : {
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        }),
  });
}

export function evidenceInput(mediaId, hit, source, quote) {
  return {
    mediaId: Number(mediaId),
    startMs: hit.startMs,
    endMs: hit.endMs,
    source,
    quote,
  };
}

export function timeLabel(milliseconds) {
  const seconds = Math.floor(milliseconds / 1000);
  return `${String(Math.floor(seconds / 60)).padStart(2, "0")}:${String(seconds % 60).padStart(2, "0")}`;
}
