/**
 * BioVision Contributions & Image Reports API (v1)
 *
 * Pure ESM Cloudflare Worker with zero external npm dependencies.
 * Strict security boundaries:
 * - Public submissions are NEVER auto-published; they land in `pending/`.
 * - Public manifest (`approved/manifest.json`) and media (`approved/media/*`)
 *   are populated ONLY through authenticated administrative approval.
 * - Rejecting a contribution permanently deletes its binary from `pending/media/`.
 * - Data minimization: raw client IPs are never stored; only a truncated salted
 *   SHA-256 hash is used for ephemeral hourly rate-limiting.
 */

const SERVICE_NAME = "biovision-contributions";
const API_VERSION = 1;

const MAX_IMAGE_BYTES = 10_485_760; // 10 MiB
const MAX_MULTIPART_OVERHEAD_BYTES = 262_144; // 256 KiB for metadata + multipart framing
const MAX_JSON_BODY_BYTES = 65_536; // 64 KiB for JSON endpoints
const DEFAULT_RATE_LIMIT_MAX_PER_HOUR = 15;
const ONE_HOUR_MS = 3_600_000;

const CONTRIBUTION_SLOTS = new Set([
  "imagem",
  "im_morfologia",
  "im_habitat",
  "im_conservacao",
]);

const REPORT_SLOTS = new Set([
  "imagem",
  "im_morfologia",
  "im_habitat",
  "im_conservacao",
  "im_reino",
  "im_filo",
  "im_classe",
  "im_ordem",
]);

const ALLOWED_LICENSE_IDS = new Set([
  "CC-BY-4.0",
  "CC-BY-SA-4.0",
  "CC0-1.0",
  "BIOVISION-PERMISSION",
]);

const ALLOWED_REPORT_REASONS = new Set([
  "missing_or_wrong_credit",
  "wrong_species",
  "copyright_or_takedown",
  "quality_or_inappropriate",
  "other",
]);

const CONTRIBUTION_STATUSES = new Set([
  "pending_review",
  "approved",
  "rejected",
]);

const REPORT_STATUSES = new Set([
  "pending_review",
  "resolved",
  "rejected",
]);

const SUBMISSION_ID_RE = /^(contrib|report)_[0-9a-fA-F-]{8,64}$/;
const CONTRIB_ID_RE = /^contrib_[0-9a-fA-F-]{8,64}$/;
const REPORT_ID_RE = /^report_[0-9a-fA-F-]{8,64}$/;
const APPROVED_MEDIA_KEY_RE = /^[a-z0-9][a-z0-9._-]{0,180}\.(jpg|png|webp)$/;

const FORBIDDEN_SCHEMES = ["http:", "javascript:", "data:", "vbscript:", "file:"];

const EXT_TO_CONTENT_TYPE = {
  jpg: "image/jpeg",
  png: "image/png",
  webp: "image/webp",
};

const TEXT_ENCODER = new TextEncoder();

function baseSecurityHeaders(cacheControl = "no-store") {
  const headers = new Headers({
    "X-Content-Type-Options": "nosniff",
    "X-Frame-Options": "DENY",
    "Referrer-Policy": "no-referrer",
  });
  if (cacheControl) {
    headers.set("Cache-Control", cacheControl);
  }
  return headers;
}

function jsonResponse(body, status = 200, { cacheControl = "no-store", extraHeaders = {} } = {}) {
  const headers = baseSecurityHeaders(cacheControl);
  headers.set("Content-Type", "application/json; charset=utf-8");
  for (const [key, value] of Object.entries(extraHeaders)) {
    headers.set(key, String(value));
  }
  return new Response(JSON.stringify(body), { status, headers });
}

function errorResponse(status, code, message, extra = {}, extraHeaders = {}) {
  return jsonResponse({ error: code, message, ...extra }, status, {
    cacheControl: "no-store",
    extraHeaders,
  });
}

function sanitizeString(value, { multiline = false } = {}) {
  if (typeof value !== "string") return null;
  let cleaned = value.replace(/\r\n?/g, "\n");
  // Strip ASCII control characters except \n and \t when multiline is allowed.
  cleaned = cleaned.replace(/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F]/g, "");
  if (!multiline) {
    cleaned = cleaned.replace(/[\n\t]+/g, " ");
  }
  return cleaned.trim();
}

function validateHttpsUrl(value) {
  let parsed;
  try {
    parsed = new URL(value);
  } catch {
    return false;
  }
  return parsed.protocol === "https:" && parsed.hostname.length > 0;
}

function detectImageFormat(bytes) {
  if (!(bytes instanceof Uint8Array)) return null;
  // JPEG: FF D8 FF
  if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) {
    return { ext: "jpg", contentType: "image/jpeg" };
  }
  // PNG: 89 50 4E 47 0D 0A 1A 0A
  if (
    bytes.length >= 8 &&
    bytes[0] === 0x89 &&
    bytes[1] === 0x50 &&
    bytes[2] === 0x4e &&
    bytes[3] === 0x47 &&
    bytes[4] === 0x0d &&
    bytes[5] === 0x0a &&
    bytes[6] === 0x1a &&
    bytes[7] === 0x0a
  ) {
    return { ext: "png", contentType: "image/png" };
  }
  // WEBP: RIFF....WEBP
  if (
    bytes.length >= 12 &&
    bytes[0] === 0x52 &&
    bytes[1] === 0x49 &&
    bytes[2] === 0x46 &&
    bytes[3] === 0x46 &&
    bytes[8] === 0x57 &&
    bytes[9] === 0x45 &&
    bytes[10] === 0x42 &&
    bytes[11] === 0x50
  ) {
    return { ext: "webp", contentType: "image/webp" };
  }
  return null;
}

async function sha256Hex(data) {
  const input = typeof data === "string" ? TEXT_ENCODER.encode(data) : data;
  const digest = await crypto.subtle.digest("SHA-256", input);
  const view = new Uint8Array(digest);
  let hex = "";
  for (let i = 0; i < view.length; i += 1) {
    hex += view[i].toString(16).padStart(2, "0");
  }
  return hex;
}

async function constantTimeEqualStrings(a, b) {
  const hashA = new Uint8Array(await crypto.subtle.digest("SHA-256", TEXT_ENCODER.encode(a)));
  const hashB = new Uint8Array(await crypto.subtle.digest("SHA-256", TEXT_ENCODER.encode(b)));
  let diff = 0;
  for (let i = 0; i < hashA.length; i += 1) {
    diff |= hashA[i] ^ hashB[i];
  }
  return diff === 0;
}

function slugifySpecies(name) {
  const normalized = name
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "")
    .slice(0, 60);
  return normalized || "species";
}

function parseContentLength(request) {
  const raw = request.headers.get("Content-Length");
  if (raw === null || raw.trim() === "") return null;
  if (!/^\d+$/.test(raw.trim())) return Number.NaN;
  return Number.parseInt(raw.trim(), 10);
}

function getClientIp(request) {
  const cfIp = request.headers.get("CF-Connecting-IP");
  if (cfIp && cfIp.trim()) return cfIp.trim();
  const xff = request.headers.get("X-Forwarded-For");
  if (xff && xff.trim()) {
    const first = xff.split(",")[0].trim();
    if (first) return first;
  }
  return "unknown";
}

function getRateLimitMax(env) {
  const raw = env?.RATE_LIMIT_MAX_PER_HOUR;
  if (raw === undefined || raw === null || String(raw).trim() === "") {
    return DEFAULT_RATE_LIMIT_MAX_PER_HOUR;
  }
  const parsed = Number.parseInt(String(raw).trim(), 10);
  if (!Number.isFinite(parsed) || parsed < 1) {
    return DEFAULT_RATE_LIMIT_MAX_PER_HOUR;
  }
  return parsed;
}

async function checkAndConsumeRateLimit(request, env, bucket) {
  const maxPerHour = getRateLimitMax(env);
  const nowMs = Date.now();
  const hourBucket = Math.floor(nowMs / ONE_HOUR_MS);
  const resetAtMs = (hourBucket + 1) * ONE_HOUR_MS;
  const retryAfterSeconds = Math.max(1, Math.ceil((resetAtMs - nowMs) / 1000));

  const salt = typeof env?.RATE_LIMIT_SALT === "string" && env.RATE_LIMIT_SALT.trim()
    ? env.RATE_LIMIT_SALT.trim()
    : "biovision-contributions-rl-v1";
  const ipHashFull = await sha256Hex(`${salt}:${getClientIp(request)}`);
  const ipHash = ipHashFull.slice(0, 16);
  const key = `ratelimit/${hourBucket}/${ipHash}.json`;

  let currentCount = 0;
  const existing = await bucket.get(key);
  if (existing) {
    try {
      const parsed = JSON.parse(await existing.text());
      if (typeof parsed?.count === "number" && Number.isFinite(parsed.count) && parsed.count >= 0) {
        currentCount = parsed.count;
      }
    } catch {
      currentCount = 0;
    }
  }

  if (currentCount >= maxPerHour) {
    return {
      allowed: false,
      retryAfterSeconds,
      remaining: 0,
      limit: maxPerHour,
    };
  }

  const nextCount = currentCount + 1;
  await bucket.put(
    key,
    JSON.stringify({
      count: nextCount,
      resetAt: new Date(resetAtMs).toISOString(),
    }),
    {
      httpMetadata: { contentType: "application/json; charset=utf-8" },
    }
  );

  return {
    allowed: true,
    retryAfterSeconds,
    remaining: Math.max(0, maxPerHour - nextCount),
    limit: maxPerHour,
  };
}

async function readJsonBody(request, maxBytes = MAX_JSON_BODY_BYTES) {
  const contentType = (request.headers.get("Content-Type") || "").toLowerCase();
  if (!contentType.includes("application/json")) {
    return {
      ok: false,
      response: errorResponse(415, "unsupported_media_type", "Expected Content-Type application/json."),
    };
  }

  const contentLength = parseContentLength(request);
  if (Number.isNaN(contentLength)) {
    return {
      ok: false,
      response: errorResponse(400, "invalid_content_length", "Invalid Content-Length header."),
    };
  }
  if (contentLength !== null && contentLength > maxBytes) {
    return {
      ok: false,
      response: errorResponse(413, "payload_too_large", `JSON payload exceeds maximum size of ${maxBytes} bytes.`),
    };
  }

  const rawBuffer = await request.arrayBuffer();
  if (rawBuffer.byteLength > maxBytes) {
    return {
      ok: false,
      response: errorResponse(413, "payload_too_large", `JSON payload exceeds maximum size of ${maxBytes} bytes.`),
    };
  }

  const rawText = new TextDecoder("utf-8").decode(rawBuffer);
  if (!rawText.trim()) {
    return {
      ok: false,
      response: errorResponse(400, "empty_body", "Request body must be a JSON object."),
    };
  }

  let parsed;
  try {
    parsed = JSON.parse(rawText);
  } catch {
    return {
      ok: false,
      response: errorResponse(400, "invalid_json", "Malformed JSON request body."),
    };
  }

  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    return {
      ok: false,
      response: errorResponse(400, "invalid_json", "Request body must be a JSON object."),
    };
  }

  return { ok: true, data: parsed };
}

async function readR2Json(bucket, key) {
  const obj = await bucket.get(key);
  if (!obj) return null;
  return JSON.parse(await obj.text());
}

async function listAllR2Keys(bucket, prefix) {
  const keys = [];
  let cursor;
  while (true) {
    const listed = await bucket.list({ prefix, cursor });
    for (const obj of listed.objects || []) {
      keys.push(obj.key);
    }
    if (!listed.truncated || !listed.cursor) {
      break;
    }
    cursor = listed.cursor;
  }
  return keys;
}

function validateContributionMetadata(meta) {
  const errors = [];
  if (!meta || typeof meta !== "object" || Array.isArray(meta)) {
    return { ok: false, errors: ["metadata must be a JSON object."] };
  }

  const speciesScientificName = sanitizeString(meta.speciesScientificName);
  if (!speciesScientificName || speciesScientificName.length > 160) {
    errors.push("speciesScientificName is required and must be 1..160 characters.");
  }

  let speciesCommonNames = "";
  if (meta.speciesCommonNames !== undefined && meta.speciesCommonNames !== null) {
    speciesCommonNames = sanitizeString(meta.speciesCommonNames);
    if (speciesCommonNames === null || speciesCommonNames.length > 240) {
      errors.push("speciesCommonNames must be a string up to 240 characters.");
    }
  }

  const imageSlot = sanitizeString(meta.imageSlot);
  if (!imageSlot || !CONTRIBUTION_SLOTS.has(imageSlot)) {
    errors.push("imageSlot must be one of: imagem, im_morfologia, im_habitat, im_conservacao.");
  }

  const authorName = sanitizeString(meta.authorName);
  if (!authorName || authorName.length < 2 || authorName.length > 120) {
    errors.push("authorName is required and must be 2..120 characters.");
  }

  let authorSource = "";
  if (meta.authorSource !== undefined && meta.authorSource !== null) {
    authorSource = sanitizeString(meta.authorSource);
    if (authorSource === null || authorSource.length > 250) {
      errors.push("authorSource must be a string up to 250 characters.");
    } else if (authorSource.length > 0) {
      const lower = authorSource.toLowerCase();
      if (lower.startsWith("http://")) {
        errors.push("authorSource must not use insecure http:// URLs; use https:// or plain text/handle.");
      } else if (FORBIDDEN_SCHEMES.some((scheme) => lower.startsWith(scheme))) {
        errors.push("authorSource contains a forbidden URI scheme.");
      } else if (lower.startsWith("https://") && !validateHttpsUrl(authorSource)) {
        errors.push("authorSource must be a valid https:// URL when starting with https://.");
      }
    }
  }

  let imageTitle = "";
  if (meta.imageTitle !== undefined && meta.imageTitle !== null) {
    imageTitle = sanitizeString(meta.imageTitle);
    if (imageTitle === null || imageTitle.length > 160) {
      errors.push("imageTitle must be a string up to 160 characters.");
    }
  }

  const licenseId = sanitizeString(meta.licenseId);
  if (!licenseId || !ALLOWED_LICENSE_IDS.has(licenseId)) {
    errors.push("licenseId is required and must be one of: CC-BY-4.0, CC-BY-SA-4.0, CC0-1.0, BIOVISION-PERMISSION.");
  }

  const licenseName = sanitizeString(meta.licenseName);
  if (!licenseName || licenseName.length > 160) {
    errors.push("licenseName is required and must be 1..160 characters.");
  }

  let licenseUrl = "";
  if (meta.licenseUrl !== undefined && meta.licenseUrl !== null) {
    licenseUrl = sanitizeString(meta.licenseUrl);
    if (licenseUrl === null || licenseUrl.length > 500) {
      errors.push("licenseUrl must be a string up to 500 characters.");
    } else if (licenseUrl.length > 0 && !validateHttpsUrl(licenseUrl)) {
      errors.push("licenseUrl must be empty or a valid https:// URL.");
    }
  }

  if (meta.authorDeclarationAccepted !== true) {
    errors.push("authorDeclarationAccepted must be strictly true.");
  }

  const declarationText = sanitizeString(meta.declarationText, { multiline: true });
  if (!declarationText || declarationText.length > 2000) {
    errors.push("declarationText is required and must be 1..2000 characters.");
  }

  let changes = "Nenhuma";
  if (meta.changes !== undefined && meta.changes !== null) {
    const cleanedChanges = sanitizeString(meta.changes);
    if (cleanedChanges === null || cleanedChanges.length > 240) {
      errors.push("changes must be a string up to 240 characters.");
    } else if (cleanedChanges.length > 0) {
      changes = cleanedChanges;
    }
  }

  if (errors.length > 0) {
    return { ok: false, errors };
  }

  return {
    ok: true,
    value: {
      speciesScientificName,
      speciesCommonNames: speciesCommonNames || "",
      imageSlot,
      authorName,
      authorSource: authorSource || "",
      imageTitle: imageTitle || "",
      licenseId,
      licenseName,
      licenseUrl: licenseUrl || "",
      authorDeclarationAccepted: true,
      declarationText,
      changes,
    },
  };
}

function validateReportPayload(payload) {
  const errors = [];

  const speciesScientificName = sanitizeString(payload.speciesScientificName);
  if (!speciesScientificName || speciesScientificName.length > 160) {
    errors.push("speciesScientificName is required and must be 1..160 characters.");
  }

  let speciesCommonNames = "";
  if (payload.speciesCommonNames !== undefined && payload.speciesCommonNames !== null) {
    speciesCommonNames = sanitizeString(payload.speciesCommonNames);
    if (speciesCommonNames === null || speciesCommonNames.length > 240) {
      errors.push("speciesCommonNames must be a string up to 240 characters.");
    }
  }

  const imageSlot = sanitizeString(payload.imageSlot);
  if (!imageSlot || !REPORT_SLOTS.has(imageSlot)) {
    errors.push(
      "imageSlot must be one of: imagem, im_morfologia, im_habitat, im_conservacao, im_reino, im_filo, im_classe, im_ordem."
    );
  }

  const imageUrl = sanitizeString(payload.imageUrl);
  if (!imageUrl || imageUrl.length > 500 || !validateHttpsUrl(imageUrl)) {
    errors.push("imageUrl is required and must be a valid https:// URL up to 500 characters.");
  }

  let currentCredit = "";
  if (payload.currentCredit !== undefined && payload.currentCredit !== null) {
    currentCredit = sanitizeString(payload.currentCredit);
    if (currentCredit === null || currentCredit.length > 500) {
      errors.push("currentCredit must be a string up to 500 characters.");
    }
  }

  const reason = sanitizeString(payload.reason);
  if (!reason || !ALLOWED_REPORT_REASONS.has(reason)) {
    errors.push(
      "reason must be one of: missing_or_wrong_credit, wrong_species, copyright_or_takedown, quality_or_inappropriate, other."
    );
  }

  let reasonLabel = "";
  if (payload.reasonLabel !== undefined && payload.reasonLabel !== null) {
    reasonLabel = sanitizeString(payload.reasonLabel);
    if (reasonLabel === null || reasonLabel.length > 160) {
      errors.push("reasonLabel must be a string up to 160 characters.");
    }
  }

  let description = "";
  if (payload.description !== undefined && payload.description !== null) {
    description = sanitizeString(payload.description, { multiline: true });
    if (description === null || description.length > 1000) {
      errors.push("description must be a string up to 1000 characters.");
    }
  }

  let suggestedCorrection = "";
  if (payload.suggestedCorrection !== undefined && payload.suggestedCorrection !== null) {
    suggestedCorrection = sanitizeString(payload.suggestedCorrection, { multiline: true });
    if (suggestedCorrection === null || suggestedCorrection.length > 500) {
      errors.push("suggestedCorrection must be a string up to 500 characters.");
    }
  }

  if (errors.length > 0) {
    return { ok: false, errors };
  }

  return {
    ok: true,
    value: {
      speciesScientificName,
      speciesCommonNames: speciesCommonNames || "",
      imageSlot,
      imageUrl,
      currentCredit: currentCredit || "",
      reason,
      reasonLabel: reasonLabel || "",
      description: description || "",
      suggestedCorrection: suggestedCorrection || "",
    },
  };
}

function validateAdminDecisionBody(body) {
  const errors = [];
  const reviewedBy = sanitizeString(body.reviewedBy);
  if (!reviewedBy || reviewedBy.length < 2 || reviewedBy.length > 120) {
    errors.push("reviewedBy is required and must be 2..120 characters.");
  }

  let reviewNote = "";
  if (body.reviewNote !== undefined && body.reviewNote !== null) {
    reviewNote = sanitizeString(body.reviewNote, { multiline: true });
    if (reviewNote === null || reviewNote.length > 1000) {
      errors.push("reviewNote must be a string up to 1000 characters.");
    }
  }

  let changes = null;
  if (body.changes !== undefined && body.changes !== null) {
    const cleaned = sanitizeString(body.changes);
    if (cleaned === null || cleaned.length > 240) {
      errors.push("changes must be a string up to 240 characters.");
    } else if (cleaned.length > 0) {
      changes = cleaned;
    }
  }

  if (errors.length > 0) {
    return { ok: false, errors };
  }

  return {
    ok: true,
    value: {
      reviewedBy,
      reviewNote: reviewNote || "",
      changes,
    },
  };
}

async function authenticateAdmin(request, env) {
  const expectedToken = typeof env?.ADMIN_TOKEN === "string" ? env.ADMIN_TOKEN.trim() : "";
  if (!expectedToken) {
    return {
      ok: false,
      response: errorResponse(503, "admin_not_configured", "Admin API is not configured."),
    };
  }

  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    return {
      ok: false,
      response: errorResponse(
        401,
        "unauthorized",
        "Missing or invalid Bearer authorization header.",
        {},
        { "WWW-Authenticate": 'Bearer realm="biovision-admin"' }
      ),
    };
  }

  const providedToken = authHeader.slice("Bearer ".length).trim();
  if (!providedToken) {
    return {
      ok: false,
      response: errorResponse(
        401,
        "unauthorized",
        "Missing or invalid Bearer authorization header.",
        {},
        { "WWW-Authenticate": 'Bearer realm="biovision-admin"' }
      ),
    };
  }

  const matches = await constantTimeEqualStrings(providedToken, expectedToken);
  if (!matches) {
    return {
      ok: false,
      response: errorResponse(
        401,
        "unauthorized",
        "Invalid Bearer token.",
        {},
        { "WWW-Authenticate": 'Bearer realm="biovision-admin"' }
      ),
    };
  }

  return { ok: true };
}

function buildPublicMediaUrl(env, requestUrl, approvedFilename) {
  const configuredBase = typeof env?.PUBLIC_MEDIA_BASE_URL === "string"
    ? env.PUBLIC_MEDIA_BASE_URL.trim()
    : "";
  if (configuredBase) {
    return `${configuredBase.replace(/\/+$/, "")}/${approvedFilename}`;
  }
  return `${requestUrl.origin}/v1/approved-media/${approvedFilename}`;
}

async function rebuildApprovedManifest(bucket, updatedAtIso) {
  const keys = await listAllR2Keys(bucket, "reviewed/contributions/");
  const approvedItems = [];

  for (const key of keys) {
    if (!key.endsWith(".json")) continue;
    const record = await readR2Json(bucket, key);
    if (!record || record.status !== "approved") continue;
    approvedItems.push({
      submissionId: record.submissionId,
      speciesScientificName: record.speciesScientificName,
      imageSlot: record.imageSlot,
      imageUrl: record.imageUrl,
      authorName: record.authorName,
      authorSource: record.authorSource || "",
      imageTitle: record.imageTitle || "",
      licenseId: record.licenseId,
      licenseName: record.licenseName,
      licenseUrl: record.licenseUrl || "",
      approvedAt: record.approvedAt,
      fileSha256: record.imageSha256,
      changes: record.changes || "Nenhuma",
    });
  }

  approvedItems.sort((a, b) => {
    const timeCmp = String(a.approvedAt || "").localeCompare(String(b.approvedAt || ""));
    if (timeCmp !== 0) return timeCmp;
    return String(a.submissionId || "").localeCompare(String(b.submissionId || ""));
  });

  const manifest = {
    schemaVersion: 1,
    updatedAt: approvedItems.length > 0 ? updatedAtIso : null,
    items: approvedItems,
  };

  await bucket.put("approved/manifest.json", JSON.stringify(manifest, null, 2) + "\n", {
    httpMetadata: { contentType: "application/json; charset=utf-8" },
  });

  return manifest;
}

async function handleCreateContribution(request, env, bucket) {
  const contentType = (request.headers.get("Content-Type") || "").toLowerCase();
  if (!contentType.includes("multipart/form-data")) {
    return errorResponse(415, "unsupported_media_type", "Expected Content-Type multipart/form-data.");
  }

  const contentLength = parseContentLength(request);
  if (Number.isNaN(contentLength)) {
    return errorResponse(400, "invalid_content_length", "Invalid Content-Length header.");
  }
  if (contentLength !== null && contentLength > MAX_IMAGE_BYTES + MAX_MULTIPART_OVERHEAD_BYTES) {
    return errorResponse(413, "payload_too_large", "Image upload exceeds maximum allowed size of 10 MB.");
  }

  const rateLimit = await checkAndConsumeRateLimit(request, env, bucket);
  if (!rateLimit.allowed) {
    return errorResponse(
      429,
      "rate_limit_exceeded",
      "Rate limit exceeded. Please try again later.",
      { retryAfterSeconds: rateLimit.retryAfterSeconds },
      { "Retry-After": String(rateLimit.retryAfterSeconds) }
    );
  }

  let formData;
  try {
    formData = await request.formData();
  } catch {
    return errorResponse(400, "invalid_multipart", "Failed to parse multipart/form-data body.");
  }

  const rawMetadata = formData.get("metadata");
  if (rawMetadata === null || rawMetadata === undefined) {
    return errorResponse(400, "missing_metadata", "Multipart field 'metadata' is required.");
  }

  let metadataText;
  if (typeof rawMetadata === "string") {
    metadataText = rawMetadata;
  } else if (typeof rawMetadata.text === "function") {
    metadataText = await rawMetadata.text();
  } else {
    return errorResponse(400, "invalid_metadata", "Multipart field 'metadata' must contain JSON.");
  }

  if (TEXT_ENCODER.encode(metadataText).byteLength > MAX_JSON_BODY_BYTES) {
    return errorResponse(413, "payload_too_large", "Metadata part exceeds maximum allowed size.");
  }

  let parsedMeta;
  try {
    parsedMeta = JSON.parse(metadataText);
  } catch {
    return errorResponse(400, "invalid_metadata_json", "Multipart field 'metadata' is not valid JSON.");
  }

  const metaValidation = validateContributionMetadata(parsedMeta);
  if (!metaValidation.ok) {
    return errorResponse(400, "validation_error", "Invalid contribution metadata.", {
      details: metaValidation.errors,
    });
  }

  const imagePart = formData.get("image");
  if (!imagePart || typeof imagePart === "string" || typeof imagePart.arrayBuffer !== "function") {
    return errorResponse(400, "missing_image", "Multipart binary field 'image' is required.");
  }

  const imageBuffer = await imagePart.arrayBuffer();
  const imageBytes = new Uint8Array(imageBuffer);
  if (imageBytes.byteLength < 1) {
    return errorResponse(400, "empty_image", "Image file must not be empty.");
  }
  if (imageBytes.byteLength > MAX_IMAGE_BYTES) {
    return errorResponse(413, "payload_too_large", "Image file exceeds maximum allowed size of 10 MB.");
  }

  const format = detectImageFormat(imageBytes);
  if (!format) {
    return errorResponse(
      415,
      "unsupported_media_type",
      "Unsupported image format. Only valid JPEG, PNG, and WEBP files are accepted."
    );
  }

  const imageSha256 = await sha256Hex(imageBytes);
  const submissionId = `contrib_${crypto.randomUUID()}`;
  const receivedAt = new Date().toISOString();
  const pendingMediaKey = `pending/media/${submissionId}.${format.ext}`;
  const pendingMetaKey = `pending/contributions/${submissionId}.json`;

  const record = {
    submissionId,
    kind: "contribution",
    status: "pending_review",
    receivedAt,
    updatedAt: receivedAt,
    ...metaValidation.value,
    imageSha256,
    imageContentType: format.contentType,
    imageExt: format.ext,
    imageSizeBytes: imageBytes.byteLength,
    pendingMediaKey,
    approvedMediaKey: null,
    approvedFilename: null,
    imageUrl: null,
    reviewedBy: null,
    reviewedAt: null,
    approvedAt: null,
    reviewNote: "",
  };

  await bucket.put(pendingMediaKey, imageBytes, {
    httpMetadata: { contentType: format.contentType },
    customMetadata: {
      submissionId,
      imageSha256,
      ext: format.ext,
    },
  });

  await bucket.put(pendingMetaKey, JSON.stringify(record, null, 2) + "\n", {
    httpMetadata: { contentType: "application/json; charset=utf-8" },
  });

  return jsonResponse(
    {
      submissionId,
      status: "pending_review",
      receivedAt,
      imageSha256,
      message: "Imagem recebida para revisão manual antes da publicação.",
    },
    201,
    { cacheControl: "no-store" }
  );
}

async function handleCreateReport(request, env, bucket) {
  const rateLimit = await checkAndConsumeRateLimit(request, env, bucket);
  if (!rateLimit.allowed) {
    return errorResponse(
      429,
      "rate_limit_exceeded",
      "Rate limit exceeded. Please try again later.",
      { retryAfterSeconds: rateLimit.retryAfterSeconds },
      { "Retry-After": String(rateLimit.retryAfterSeconds) }
    );
  }

  const parsed = await readJsonBody(request, MAX_JSON_BODY_BYTES);
  if (!parsed.ok) return parsed.response;

  const validation = validateReportPayload(parsed.data);
  if (!validation.ok) {
    return errorResponse(400, "validation_error", "Invalid report payload.", {
      details: validation.errors,
    });
  }

  const reportId = `report_${crypto.randomUUID()}`;
  const receivedAt = new Date().toISOString();
  const pendingKey = `pending/reports/${reportId}.json`;

  const record = {
    reportId,
    kind: "report",
    status: "pending_review",
    receivedAt,
    updatedAt: receivedAt,
    ...validation.value,
    reviewedBy: null,
    reviewedAt: null,
    reviewNote: "",
  };

  await bucket.put(pendingKey, JSON.stringify(record, null, 2) + "\n", {
    httpMetadata: { contentType: "application/json; charset=utf-8" },
  });

  return jsonResponse(
    {
      reportId,
      status: "pending_review",
      receivedAt,
      message: "Relato registrado para análise da equipe.",
    },
    201,
    { cacheControl: "no-store" }
  );
}

async function handleSubmissionStatus(id, bucket) {
  if (!SUBMISSION_ID_RE.test(id)) {
    return errorResponse(404, "not_found", "Submission not found.");
  }

  const isContrib = id.startsWith("contrib_");
  const folder = isContrib ? "contributions" : "reports";
  const kind = isContrib ? "contribution" : "report";

  const record =
    (await readR2Json(bucket, `reviewed/${folder}/${id}.json`)) ||
    (await readR2Json(bucket, `pending/${folder}/${id}.json`));

  if (!record) {
    return errorResponse(404, "not_found", "Submission not found.");
  }

  return jsonResponse(
    {
      id,
      kind,
      status: record.status,
      updatedAt: record.updatedAt || record.receivedAt,
      reviewNote: record.reviewNote || "",
    },
    200,
    { cacheControl: "no-store" }
  );
}

async function handleApprovedManifest(bucket) {
  const obj = await bucket.get("approved/manifest.json");
  if (!obj) {
    return jsonResponse(
      {
        schemaVersion: 1,
        updatedAt: null,
        items: [],
      },
      200,
      { cacheControl: "public, max-age=300" }
    );
  }

  const manifestText = await obj.text();
  const headers = baseSecurityHeaders("public, max-age=300");
  headers.set("Content-Type", "application/json; charset=utf-8");
  return new Response(manifestText, { status: 200, headers });
}

async function handleApprovedMedia(rawKey, bucket) {
  if (
    !rawKey ||
    rawKey.includes("/") ||
    rawKey.includes("\\") ||
    rawKey.includes("..") ||
    rawKey.includes("%") ||
    !APPROVED_MEDIA_KEY_RE.test(rawKey)
  ) {
    return errorResponse(400, "invalid_media_key", "Invalid approved media key.");
  }

  const obj = await bucket.get(`approved/media/${rawKey}`);
  if (!obj) {
    return errorResponse(404, "not_found", "Approved media not found.");
  }

  const ext = rawKey.slice(rawKey.lastIndexOf(".") + 1).toLowerCase();
  const contentType = obj.httpMetadata?.contentType || EXT_TO_CONTENT_TYPE[ext] || "application/octet-stream";
  const headers = baseSecurityHeaders("public, max-age=31536000, immutable");
  headers.set("Content-Type", contentType);
  if (obj.etag) {
    headers.set("ETag", obj.etag);
  }
  return new Response(obj.body, { status: 200, headers });
}

async function handleAdminListContributions(url, bucket) {
  const status = (url.searchParams.get("status") || "pending_review").trim();
  if (!CONTRIBUTION_STATUSES.has(status)) {
    return errorResponse(400, "invalid_status", "status must be one of: pending_review, approved, rejected.");
  }

  const prefix = status === "pending_review" ? "pending/contributions/" : "reviewed/contributions/";
  const keys = await listAllR2Keys(bucket, prefix);
  const items = [];
  for (const key of keys) {
    if (!key.endsWith(".json")) continue;
    const record = await readR2Json(bucket, key);
    if (!record) continue;
    if (status === "pending_review" || record.status === status) {
      items.push(record);
    }
  }

  items.sort((a, b) => String(b.updatedAt || b.receivedAt || "").localeCompare(String(a.updatedAt || a.receivedAt || "")));

  return jsonResponse({ status, count: items.length, items }, 200, { cacheControl: "no-store" });
}

async function handleAdminGetContributionMedia(id, bucket) {
  if (!CONTRIB_ID_RE.test(id)) {
    return errorResponse(400, "invalid_id", "Invalid contribution ID.");
  }

  const record =
    (await readR2Json(bucket, `pending/contributions/${id}.json`)) ||
    (await readR2Json(bucket, `reviewed/contributions/${id}.json`));

  if (!record) {
    return errorResponse(404, "not_found", "Contribution not found.");
  }

  const mediaKey = record.status === "approved" ? record.approvedMediaKey : record.pendingMediaKey;
  if (!mediaKey) {
    return errorResponse(404, "media_not_found", "Media file is no longer stored for this contribution.");
  }

  const obj = await bucket.get(mediaKey);
  if (!obj) {
    return errorResponse(404, "media_not_found", "Media file not found in storage.");
  }

  const contentType = obj.httpMetadata?.contentType || record.imageContentType || "application/octet-stream";
  const headers = baseSecurityHeaders("no-store");
  headers.set("Content-Type", contentType);
  if (record.imageSha256) {
    headers.set("X-BioVision-SHA256", record.imageSha256);
  }
  return new Response(obj.body, { status: 200, headers });
}

async function handleAdminApproveContribution(id, request, url, env, bucket) {
  if (!CONTRIB_ID_RE.test(id)) {
    return errorResponse(400, "invalid_id", "Invalid contribution ID.");
  }

  const parsedBody = await readJsonBody(request, MAX_JSON_BODY_BYTES);
  if (!parsedBody.ok) return parsedBody.response;

  const decision = validateAdminDecisionBody(parsedBody.data);
  if (!decision.ok) {
    return errorResponse(400, "validation_error", "Invalid approval payload.", {
      details: decision.errors,
    });
  }

  const pendingKey = `pending/contributions/${id}.json`;
  const record = await readR2Json(bucket, pendingKey);
  if (!record) {
    const existingReviewed = await readR2Json(bucket, `reviewed/contributions/${id}.json`);
    if (existingReviewed) {
      return errorResponse(409, "already_reviewed", `Contribution ${id} was already reviewed (${existingReviewed.status}).`);
    }
    return errorResponse(404, "not_found", "Pending contribution not found.");
  }

  const pendingMediaKey = record.pendingMediaKey || `pending/media/${id}.${record.imageExt}`;
  const pendingMediaObj = await bucket.get(pendingMediaKey);
  if (!pendingMediaObj) {
    return errorResponse(404, "media_not_found", "Pending media binary not found.");
  }

  const mediaBytes = new Uint8Array(await pendingMediaObj.arrayBuffer());
  const speciesSlug = slugifySpecies(record.speciesScientificName);
  const approvedFilename = `${speciesSlug}_${record.imageSlot}_${id}.${record.imageExt}`;
  const approvedMediaKey = `approved/media/${approvedFilename}`;
  const nowIso = new Date().toISOString();
  const imageUrl = buildPublicMediaUrl(env, url, approvedFilename);

  await bucket.put(approvedMediaKey, mediaBytes, {
    httpMetadata: {
      contentType: pendingMediaObj.httpMetadata?.contentType || record.imageContentType,
    },
    customMetadata: {
      submissionId: id,
      imageSha256: record.imageSha256,
      licenseId: record.licenseId,
    },
  });

  const reviewedRecord = {
    ...record,
    status: "approved",
    changes: decision.value.changes || record.changes || "Nenhuma",
    reviewedBy: decision.value.reviewedBy,
    reviewNote: decision.value.reviewNote,
    reviewedAt: nowIso,
    approvedAt: nowIso,
    updatedAt: nowIso,
    pendingMediaKey: null,
    approvedMediaKey,
    approvedFilename,
    imageUrl,
  };

  await bucket.put(`reviewed/contributions/${id}.json`, JSON.stringify(reviewedRecord, null, 2) + "\n", {
    httpMetadata: { contentType: "application/json; charset=utf-8" },
  });

  await bucket.delete(pendingMediaKey);
  await bucket.delete(pendingKey);

  const manifest = await rebuildApprovedManifest(bucket, nowIso);

  return jsonResponse(
    {
      submissionId: id,
      status: "approved",
      approvedAt: nowIso,
      imageUrl,
      manifestCount: manifest.items.length,
      record: reviewedRecord,
    },
    200,
    { cacheControl: "no-store" }
  );
}

async function handleAdminRejectContribution(id, request, bucket) {
  if (!CONTRIB_ID_RE.test(id)) {
    return errorResponse(400, "invalid_id", "Invalid contribution ID.");
  }

  const parsedBody = await readJsonBody(request, MAX_JSON_BODY_BYTES);
  if (!parsedBody.ok) return parsedBody.response;

  const decision = validateAdminDecisionBody(parsedBody.data);
  if (!decision.ok) {
    return errorResponse(400, "validation_error", "Invalid rejection payload.", {
      details: decision.errors,
    });
  }

  const pendingKey = `pending/contributions/${id}.json`;
  const record = await readR2Json(bucket, pendingKey);
  if (!record) {
    const existingReviewed = await readR2Json(bucket, `reviewed/contributions/${id}.json`);
    if (existingReviewed) {
      return errorResponse(409, "already_reviewed", `Contribution ${id} was already reviewed (${existingReviewed.status}).`);
    }
    return errorResponse(404, "not_found", "Pending contribution not found.");
  }

  const pendingMediaKey = record.pendingMediaKey || `pending/media/${id}.${record.imageExt}`;
  const nowIso = new Date().toISOString();

  // Data minimization: remove pending binary immediately on rejection.
  await bucket.delete(pendingMediaKey);

  const reviewedRecord = {
    ...record,
    status: "rejected",
    reviewedBy: decision.value.reviewedBy,
    reviewNote: decision.value.reviewNote,
    reviewedAt: nowIso,
    updatedAt: nowIso,
    pendingMediaKey: null,
    mediaDeletedAt: nowIso,
  };

  await bucket.put(`reviewed/contributions/${id}.json`, JSON.stringify(reviewedRecord, null, 2) + "\n", {
    httpMetadata: { contentType: "application/json; charset=utf-8" },
  });

  await bucket.delete(pendingKey);

  return jsonResponse(
    {
      submissionId: id,
      status: "rejected",
      reviewedAt: nowIso,
      record: reviewedRecord,
    },
    200,
    { cacheControl: "no-store" }
  );
}

async function handleAdminListReports(url, bucket) {
  const status = (url.searchParams.get("status") || "pending_review").trim();
  if (!REPORT_STATUSES.has(status)) {
    return errorResponse(400, "invalid_status", "status must be one of: pending_review, resolved, rejected.");
  }

  const prefix = status === "pending_review" ? "pending/reports/" : "reviewed/reports/";
  const keys = await listAllR2Keys(bucket, prefix);
  const items = [];
  for (const key of keys) {
    if (!key.endsWith(".json")) continue;
    const record = await readR2Json(bucket, key);
    if (!record) continue;
    if (status === "pending_review" || record.status === status) {
      items.push(record);
    }
  }

  items.sort((a, b) => String(b.updatedAt || b.receivedAt || "").localeCompare(String(a.updatedAt || a.receivedAt || "")));

  return jsonResponse({ status, count: items.length, items }, 200, { cacheControl: "no-store" });
}

async function handleAdminDecideReport(id, targetStatus, request, bucket) {
  if (!REPORT_ID_RE.test(id)) {
    return errorResponse(400, "invalid_id", "Invalid report ID.");
  }

  const parsedBody = await readJsonBody(request, MAX_JSON_BODY_BYTES);
  if (!parsedBody.ok) return parsedBody.response;

  const decision = validateAdminDecisionBody(parsedBody.data);
  if (!decision.ok) {
    return errorResponse(400, "validation_error", "Invalid report decision payload.", {
      details: decision.errors,
    });
  }

  const pendingKey = `pending/reports/${id}.json`;
  const record = await readR2Json(bucket, pendingKey);
  if (!record) {
    const existingReviewed = await readR2Json(bucket, `reviewed/reports/${id}.json`);
    if (existingReviewed) {
      return errorResponse(409, "already_reviewed", `Report ${id} was already reviewed (${existingReviewed.status}).`);
    }
    return errorResponse(404, "not_found", "Pending report not found.");
  }

  const nowIso = new Date().toISOString();
  const reviewedRecord = {
    ...record,
    status: targetStatus,
    reviewedBy: decision.value.reviewedBy,
    reviewNote: decision.value.reviewNote,
    reviewedAt: nowIso,
    updatedAt: nowIso,
  };

  await bucket.put(`reviewed/reports/${id}.json`, JSON.stringify(reviewedRecord, null, 2) + "\n", {
    httpMetadata: { contentType: "application/json; charset=utf-8" },
  });

  await bucket.delete(pendingKey);

  return jsonResponse(
    {
      reportId: id,
      status: targetStatus,
      reviewedAt: nowIso,
      record: reviewedRecord,
    },
    200,
    { cacheControl: "no-store" }
  );
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const { pathname } = url;
    const method = request.method.toUpperCase();

    // 1. Health endpoint (does not require R2)
    if (pathname === "/v1/health") {
      if (method !== "GET") {
        return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "GET" });
      }
      return jsonResponse(
        {
          status: "ok",
          service: SERVICE_NAME,
          version: API_VERSION,
        },
        200,
        { cacheControl: "no-store" }
      );
    }

    const bucket = env?.CONTRIBUTIONS_BUCKET;
    if (!bucket) {
      return errorResponse(503, "storage_not_configured", "R2 storage binding is not configured.");
    }

    // 2. Public contribution submission
    if (pathname === "/v1/contributions") {
      if (method !== "POST") {
        return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "POST" });
      }
      return handleCreateContribution(request, env, bucket);
    }

    // 3. Public image report submission
    if (pathname === "/v1/reports") {
      if (method !== "POST") {
        return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "POST" });
      }
      return handleCreateReport(request, env, bucket);
    }

    // 4. Public submission status lookup
    const statusMatch = pathname.match(/^\/v1\/submissions\/([^/]+)\/status$/);
    if (statusMatch) {
      if (method !== "GET") {
        return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "GET" });
      }
      return handleSubmissionStatus(statusMatch[1], bucket);
    }

    // 5. Public approved manifest
    if (pathname === "/v1/approved-manifest.json") {
      if (method !== "GET") {
        return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "GET" });
      }
      return handleApprovedManifest(bucket);
    }

    // 6. Public approved media (strictly approved/media/<key>, never pending/)
    if (pathname.startsWith("/v1/approved-media/")) {
      if (method !== "GET") {
        return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "GET" });
      }
      const rawKey = pathname.slice("/v1/approved-media/".length);
      return handleApprovedMedia(rawKey, bucket);
    }

    // 7. Admin routes (all under /v1/admin/*)
    if (pathname.startsWith("/v1/admin/")) {
      const auth = await authenticateAdmin(request, env);
      if (!auth.ok) return auth.response;

      if (pathname === "/v1/admin/contributions") {
        if (method !== "GET") {
          return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "GET" });
        }
        return handleAdminListContributions(url, bucket);
      }

      const adminMediaMatch = pathname.match(/^\/v1\/admin\/contributions\/([^/]+)\/media$/);
      if (adminMediaMatch) {
        if (method !== "GET") {
          return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "GET" });
        }
        return handleAdminGetContributionMedia(adminMediaMatch[1], bucket);
      }

      const adminApproveMatch = pathname.match(/^\/v1\/admin\/contributions\/([^/]+)\/approve$/);
      if (adminApproveMatch) {
        if (method !== "POST") {
          return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "POST" });
        }
        return handleAdminApproveContribution(adminApproveMatch[1], request, url, env, bucket);
      }

      const adminRejectMatch = pathname.match(/^\/v1\/admin\/contributions\/([^/]+)\/reject$/);
      if (adminRejectMatch) {
        if (method !== "POST") {
          return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "POST" });
        }
        return handleAdminRejectContribution(adminRejectMatch[1], request, bucket);
      }

      if (pathname === "/v1/admin/reports") {
        if (method !== "GET") {
          return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "GET" });
        }
        return handleAdminListReports(url, bucket);
      }

      const adminReportResolveMatch = pathname.match(/^\/v1\/admin\/reports\/([^/]+)\/resolve$/);
      if (adminReportResolveMatch) {
        if (method !== "POST") {
          return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "POST" });
        }
        return handleAdminDecideReport(adminReportResolveMatch[1], "resolved", request, bucket);
      }

      const adminReportRejectMatch = pathname.match(/^\/v1\/admin\/reports\/([^/]+)\/reject$/);
      if (adminReportRejectMatch) {
        if (method !== "POST") {
          return errorResponse(405, "method_not_allowed", "Method not allowed.", {}, { Allow: "POST" });
        }
        return handleAdminDecideReport(adminReportRejectMatch[1], "rejected", request, bucket);
      }

      return errorResponse(404, "not_found", "Admin route not found.");
    }

    return errorResponse(404, "not_found", "Route not found.");
  },
};
