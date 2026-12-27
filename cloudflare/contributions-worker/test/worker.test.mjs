import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";

import worker from "../src/index.mjs";

const ADMIN_TOKEN = "test-admin-secret-token-for-unit-tests-only-0123456789";

// Minimal valid image headers (magic bytes)
const VALID_JPEG = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0x4a, 0x46, 0x49, 0x46, 0x00, 0x01, 0xff, 0xd9]);
const VALID_PNG = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00, 0x00, 0x00, 0x0d]);
const VALID_WEBP = new Uint8Array([
  0x52, 0x49, 0x46, 0x46, // RIFF
  0x24, 0x00, 0x00, 0x00, // size
  0x57, 0x45, 0x42, 0x50, // WEBP
  0x56, 0x50, 0x38, 0x20, // VP8
]);

class MockR2Object {
  constructor(key, bytes, { httpMetadata = {}, customMetadata = {} } = {}) {
    this.key = key;
    this._bytes = new Uint8Array(bytes);
    this.size = this._bytes.byteLength;
    this.httpMetadata = { ...httpMetadata };
    this.customMetadata = { ...customMetadata };
    this.etag = `"${crypto.createHash("md5").update(this._bytes).digest("hex")}"`;
  }

  get body() {
    return new Uint8Array(this._bytes);
  }

  async arrayBuffer() {
    return this._bytes.buffer.slice(this._bytes.byteOffset, this._bytes.byteOffset + this._bytes.byteLength);
  }

  async text() {
    return new TextDecoder("utf-8").decode(this._bytes);
  }
}

class MockR2Bucket {
  constructor() {
    this.store = new Map();
  }

  async put(key, value, options = {}) {
    let bytes;
    if (typeof value === "string") {
      bytes = new TextEncoder().encode(value);
    } else if (value instanceof Uint8Array) {
      bytes = new Uint8Array(value);
    } else if (value instanceof ArrayBuffer) {
      bytes = new Uint8Array(value);
    } else if (ArrayBuffer.isView(value)) {
      bytes = new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
    } else {
      throw new TypeError(`Unsupported put value type for key ${key}`);
    }
    const obj = new MockR2Object(key, bytes, options);
    this.store.set(key, obj);
    return obj;
  }

  async get(key) {
    const obj = this.store.get(key);
    if (!obj) return null;
    return new MockR2Object(obj.key, obj._bytes, {
      httpMetadata: obj.httpMetadata,
      customMetadata: obj.customMetadata,
    });
  }

  async delete(keys) {
    if (Array.isArray(keys)) {
      for (const key of keys) this.store.delete(key);
    } else {
      this.store.delete(keys);
    }
  }

  async list({ prefix = "", cursor, limit = 1000 } = {}) {
    const allKeys = [...this.store.keys()]
      .filter((k) => k.startsWith(prefix))
      .sort();
    const startIdx = cursor ? Number.parseInt(cursor, 10) : 0;
    const slice = allKeys.slice(startIdx, startIdx + limit);
    const truncated = startIdx + limit < allKeys.length;
    return {
      objects: slice.map((k) => {
        const obj = this.store.get(k);
        return { key: k, size: obj.size, etag: obj.etag };
      }),
      truncated,
      cursor: truncated ? String(startIdx + limit) : undefined,
    };
  }
}

function makeEnv(overrides = {}) {
  return {
    CONTRIBUTIONS_BUCKET: new MockR2Bucket(),
    ADMIN_TOKEN,
    RATE_LIMIT_MAX_PER_HOUR: "15",
    RATE_LIMIT_SALT: "unit-test-salt",
    ...overrides,
  };
}

function validContributionMetadata(overrides = {}) {
  return {
    speciesScientificName: "Ramphastos toco",
    speciesCommonNames: "Tucano-toco",
    imageSlot: "imagem",
    authorName: "Maria Silva",
    authorSource: "https://example.org/maria-silva",
    imageTitle: "Tucano-toco em galho nativo",
    licenseId: "CC-BY-4.0",
    licenseName: "Creative Commons Attribution 4.0 International",
    licenseUrl: "https://creativecommons.org/licenses/by/4.0/",
    authorDeclarationAccepted: true,
    declarationText: "Declaro ser o autor original desta fotografia e conceder a licença selecionada.",
    ...overrides,
  };
}

function buildContributionRequest({
  metadata = validContributionMetadata(),
  imageBytes = VALID_JPEG,
  imageFilename = "tucano.jpg",
  imageType = "image/jpeg",
  ip = "203.0.113.10",
  extraHeaders = {},
} = {}) {
  const form = new FormData();
  if (metadata !== undefined) {
    form.append("metadata", typeof metadata === "string" ? metadata : JSON.stringify(metadata));
  }
  if (imageBytes !== undefined) {
    form.append("image", new Blob([imageBytes], { type: imageType }), imageFilename);
  }
  const headers = new Headers({
    "CF-Connecting-IP": ip,
    ...extraHeaders,
  });
  return new Request("https://contributions.biovision.test/v1/contributions", {
    method: "POST",
    body: form,
    headers,
  });
}

function validReportPayload(overrides = {}) {
  return {
    speciesScientificName: "Ramphastos toco",
    speciesCommonNames: "Tucano-toco",
    imageSlot: "im_classe",
    imageUrl: "https://biovision-images.example.test/especies886/Classe/Aves.png",
    currentCredit: "Crédito anterior",
    reason: "missing_or_wrong_credit",
    reasonLabel: "Crédito ausente ou incorreto",
    description: "A autoria exibida não corresponde ao fotógrafo original.",
    suggestedCorrection: "Atribuir ao autor correto conforme fonte original.",
    ...overrides,
  };
}

function buildJsonRequest(url, payload, { method = "POST", ip = "203.0.113.20", token, headers: customHeaders = {} } = {}) {
  const headers = new Headers({
    "Content-Type": "application/json",
    "CF-Connecting-IP": ip,
    ...customHeaders,
  });
  if (token !== undefined) {
    headers.set("Authorization", `Bearer ${token}`);
  }
  return new Request(url, {
    method,
    headers,
    body: payload === undefined ? undefined : JSON.stringify(payload),
  });
}

test("GET /v1/health returns exact contract and security headers", async () => {
  const env = makeEnv();
  const res = await worker.fetch(new Request("https://contributions.biovision.test/v1/health"), env);
  assert.equal(res.status, 200);
  assert.equal(res.headers.get("X-Content-Type-Options"), "nosniff");
  assert.equal(res.headers.get("Cache-Control"), "no-store");
  const body = await res.json();
  assert.deepEqual(body, {
    status: "ok",
    service: "biovision-contributions",
    version: 1,
  });
});

test("POST /v1/contributions accepts valid JPEG/PNG/WEBP, hashes SHA-256, never auto-publishes, and minimizes IP data", async () => {
  const env = makeEnv();
  const rawIp = "198.51.100.42";

  for (const [label, bytes, expectedExt] of [
    ["jpeg", VALID_JPEG, "jpg"],
    ["png", VALID_PNG, "png"],
    ["webp", VALID_WEBP, "webp"],
  ]) {
    const req = buildContributionRequest({
      metadata: validContributionMetadata({ authorSource: "@fotografo_campo" }),
      imageBytes: bytes,
      imageFilename: `sample.${expectedExt}`,
      ip: rawIp,
    });
    const res = await worker.fetch(req, env);
    assert.equal(res.status, 201, `Expected 201 for ${label}`);
    const body = await res.json();

    assert.match(body.submissionId, /^contrib_[0-9a-f-]+$/);
    assert.equal(body.status, "pending_review");
    assert.ok(Date.parse(body.receivedAt) > 0);
    const expectedHash = crypto.createHash("sha256").update(bytes).digest("hex");
    assert.equal(body.imageSha256, expectedHash);
    assert.equal(body.message, "Imagem recebida para revisão manual antes da publicação.");

    assert.ok(env.CONTRIBUTIONS_BUCKET.store.has(`pending/media/${body.submissionId}.${expectedExt}`));
    assert.ok(env.CONTRIBUTIONS_BUCKET.store.has(`pending/contributions/${body.submissionId}.json`));

    // Status endpoint works and does not leak private fields
    const statusRes = await worker.fetch(
      new Request(`https://contributions.biovision.test/v1/submissions/${body.submissionId}/status`),
      env
    );
    assert.equal(statusRes.status, 200);
    const statusBody = await statusRes.json();
    assert.deepEqual(Object.keys(statusBody).sort(), ["id", "kind", "reviewNote", "status", "updatedAt"]);
    assert.equal(statusBody.id, body.submissionId);
    assert.equal(statusBody.kind, "contribution");
    assert.equal(statusBody.status, "pending_review");
  }

  // Verify raw IP NEVER appears in any R2 key or stored JSON
  for (const [key, obj] of env.CONTRIBUTIONS_BUCKET.store.entries()) {
    assert.ok(!key.includes(rawIp), `Raw IP leaked in R2 key ${key}`);
    if (key.endsWith(".json")) {
      const text = await obj.text();
      assert.ok(!text.includes(rawIp), `Raw IP leaked in R2 object ${key}`);
    }
  }

  // Pending uploads MUST NOT appear in approved-manifest.json
  const manifestRes = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/approved-manifest.json"),
    env
  );
  assert.equal(manifestRes.status, 200);
  const manifest = await manifestRes.json();
  assert.deepEqual(manifest, {
    schemaVersion: 1,
    updatedAt: null,
    items: [],
  });

  // Pending media MUST NOT be reachable via /v1/approved-media/ (nor via traversal)
  const pendingKey = [...env.CONTRIBUTIONS_BUCKET.store.keys()].find((k) => k.startsWith("pending/media/"));
  const pendingFilename = pendingKey.split("/").pop();
  const directPendingRes = await worker.fetch(
    new Request(`https://contributions.biovision.test/v1/approved-media/${pendingFilename}`),
    env
  );
  assert.equal(directPendingRes.status, 404);

  const traversalRes = await worker.fetch(
    new Request(`https://contributions.biovision.test/v1/approved-media/..%2F..%2Fpending%2Fmedia%2F${pendingFilename}`),
    env
  );
  assert.equal(traversalRes.status, 400);
});

test("POST /v1/contributions rejects invalid format (415), >10MB (413), missing license (400), unaccepted declaration (400), and http:// authorSource (400)", async () => {
  const env = makeEnv({ RATE_LIMIT_MAX_PER_HOUR: "50" });

  // 1. Invalid magic bytes -> 415
  const fakeImage = new TextEncoder().encode("NOT A REAL IMAGE FILE");
  const badFormatRes = await worker.fetch(
    buildContributionRequest({ imageBytes: fakeImage, imageFilename: "fake.jpg" }),
    env
  );
  assert.equal(badFormatRes.status, 415);

  // 2. Oversized image (> 10 MB) -> 413
  const oversized = new Uint8Array(10_485_761);
  oversized.set(VALID_JPEG, 0);
  const tooLargeRes = await worker.fetch(
    buildContributionRequest({ imageBytes: oversized }),
    env
  );
  assert.equal(tooLargeRes.status, 413);

  // 3. Missing licenseId -> 400 (NEVER default to CC0!)
  const metaNoLicense = validContributionMetadata();
  delete metaNoLicense.licenseId;
  const noLicenseRes = await worker.fetch(
    buildContributionRequest({ metadata: metaNoLicense }),
    env
  );
  assert.equal(noLicenseRes.status, 400);

  // 4. Unsupported licenseId -> 400
  const badLicenseRes = await worker.fetch(
    buildContributionRequest({ metadata: validContributionMetadata({ licenseId: "ALL-RIGHTS-RESERVED" }) }),
    env
  );
  assert.equal(badLicenseRes.status, 400);

  // 5. authorDeclarationAccepted !== true -> 400
  const falseDeclRes = await worker.fetch(
    buildContributionRequest({ metadata: validContributionMetadata({ authorDeclarationAccepted: false }) }),
    env
  );
  assert.equal(falseDeclRes.status, 400);

  const stringDeclRes = await worker.fetch(
    buildContributionRequest({ metadata: validContributionMetadata({ authorDeclarationAccepted: "true" }) }),
    env
  );
  assert.equal(stringDeclRes.status, 400);

  // 6. Empty declarationText -> 400
  const emptyDeclTextRes = await worker.fetch(
    buildContributionRequest({ metadata: validContributionMetadata({ declarationText: "   " }) }),
    env
  );
  assert.equal(emptyDeclTextRes.status, 400);

  // 7. Insecure http:// in authorSource -> 400
  const httpSourceRes = await worker.fetch(
    buildContributionRequest({ metadata: validContributionMetadata({ authorSource: "http://example.org/perfil" }) }),
    env
  );
  assert.equal(httpSourceRes.status, 400);

  // 8. Insecure http:// in licenseUrl -> 400
  const httpLicenseUrlRes = await worker.fetch(
    buildContributionRequest({ metadata: validContributionMetadata({ licenseUrl: "http://creativecommons.org/licenses/by/4.0/" }) }),
    env
  );
  assert.equal(httpLicenseUrlRes.status, 400);

  // 9. Disallowed slot for contributions (taxonomic slot) -> 400
  const badSlotRes = await worker.fetch(
    buildContributionRequest({ metadata: validContributionMetadata({ imageSlot: "im_classe" }) }),
    env
  );
  assert.equal(badSlotRes.status, 400);

  // Verify nothing was persisted to pending/
  const pendingKeys = [...env.CONTRIBUTIONS_BUCKET.store.keys()].filter((k) => k.startsWith("pending/"));
  assert.equal(pendingKeys.length, 0);
});

test("Rate limiting returns 429 with Retry-After header after configured hourly limit", async () => {
  const env = makeEnv({ RATE_LIMIT_MAX_PER_HOUR: "2" });
  const ip = "203.0.113.77";

  const r1 = await worker.fetch(buildContributionRequest({ ip }), env);
  assert.equal(r1.status, 201);

  const r2 = await worker.fetch(
    buildJsonRequest("https://contributions.biovision.test/v1/reports", validReportPayload(), { ip }),
    env
  );
  assert.equal(r2.status, 201);

  const r3 = await worker.fetch(buildContributionRequest({ ip }), env);
  assert.equal(r3.status, 429);
  const retryAfter = Number.parseInt(r3.headers.get("Retry-After") || "0", 10);
  assert.ok(retryAfter >= 1 && retryAfter <= 3600, `Expected valid Retry-After, got ${retryAfter}`);

  // Different IP is unaffected
  const rOther = await worker.fetch(buildContributionRequest({ ip: "203.0.113.88" }), env);
  assert.equal(rOther.status, 201);
});

test("Admin routes return 503 when ADMIN_TOKEN is missing and 401 for missing/wrong bearer token", async () => {
  const envNoToken = makeEnv({ ADMIN_TOKEN: "" });
  const res503 = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/admin/contributions", {
      headers: { Authorization: "Bearer anything" },
    }),
    envNoToken
  );
  assert.equal(res503.status, 503);
  const body503 = await res503.json();
  assert.equal(body503.error, "admin_not_configured");
  assert.ok(!JSON.stringify(body503).includes(ADMIN_TOKEN));

  const env = makeEnv();
  const resNoAuth = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/admin/contributions"),
    env
  );
  assert.equal(resNoAuth.status, 401);

  const resWrongToken = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/admin/contributions", {
      headers: { Authorization: "Bearer wrong-token" },
    }),
    env
  );
  assert.equal(resWrongToken.status, 401);
});

test("Admin approval moves media to approved/, removes pending/, rebuilds manifest, and updates status", async () => {
  const env = makeEnv();

  const submitRes = await worker.fetch(
    buildContributionRequest({
      metadata: validContributionMetadata({
        speciesScientificName: "Panthera onca",
        imageSlot: "im_habitat",
        licenseId: "CC-BY-SA-4.0",
        licenseName: "Creative Commons Attribution-ShareAlike 4.0 International",
        licenseUrl: "https://creativecommons.org/licenses/by-sa/4.0/",
      }),
      imageBytes: VALID_PNG,
      imageFilename: "onca.png",
      imageType: "image/png",
    }),
    env
  );
  assert.equal(submitRes.status, 201);
  const { submissionId, imageSha256 } = await submitRes.json();

  // Admin lists pending contributions
  const listRes = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/admin/contributions?status=pending_review", {
      headers: { Authorization: `Bearer ${ADMIN_TOKEN}` },
    }),
    env
  );
  assert.equal(listRes.status, 200);
  const listBody = await listRes.json();
  assert.equal(listBody.count, 1);
  assert.equal(listBody.items[0].submissionId, submissionId);

  // Admin downloads pending media for inspection
  const mediaRes = await worker.fetch(
    new Request(`https://contributions.biovision.test/v1/admin/contributions/${submissionId}/media`, {
      headers: { Authorization: `Bearer ${ADMIN_TOKEN}` },
    }),
    env
  );
  assert.equal(mediaRes.status, 200);
  assert.equal(mediaRes.headers.get("Content-Type"), "image/png");
  assert.equal(mediaRes.headers.get("Cache-Control"), "no-store");
  assert.deepEqual(new Uint8Array(await mediaRes.arrayBuffer()), VALID_PNG);

  // Admin approves contribution
  const approveRes = await worker.fetch(
    buildJsonRequest(
      `https://contributions.biovision.test/v1/admin/contributions/${submissionId}/approve`,
      {
        reviewedBy: "Curadoria BioVision",
        reviewNote: "Espécie e licença CC-BY-SA-4.0 conferidas.",
      },
      { token: ADMIN_TOKEN }
    ),
    env
  );
  assert.equal(approveRes.status, 200);
  const approveBody = await approveRes.json();
  assert.equal(approveBody.status, "approved");
  const expectedFilename = `panthera_onca_im_habitat_${submissionId}.png`;
  const expectedUrl = `https://contributions.biovision.test/v1/approved-media/${expectedFilename}`;
  assert.equal(approveBody.imageUrl, expectedUrl);

  // Pending keys removed, approved & reviewed keys present
  assert.ok(!env.CONTRIBUTIONS_BUCKET.store.has(`pending/media/${submissionId}.png`));
  assert.ok(!env.CONTRIBUTIONS_BUCKET.store.has(`pending/contributions/${submissionId}.json`));
  assert.ok(env.CONTRIBUTIONS_BUCKET.store.has(`approved/media/${expectedFilename}`));
  assert.ok(env.CONTRIBUTIONS_BUCKET.store.has(`reviewed/contributions/${submissionId}.json`));

  // Public manifest reflects exact item contract and exact author-chosen license
  const manifestRes = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/approved-manifest.json"),
    env
  );
  assert.equal(manifestRes.status, 200);
  const manifest = await manifestRes.json();
  assert.equal(manifest.schemaVersion, 1);
  assert.ok(manifest.updatedAt);
  assert.equal(manifest.items.length, 1);
  assert.deepEqual(manifest.items[0], {
    submissionId,
    speciesScientificName: "Panthera onca",
    imageSlot: "im_habitat",
    imageUrl: expectedUrl,
    authorName: "Maria Silva",
    authorSource: "https://example.org/maria-silva",
    imageTitle: "Tucano-toco em galho nativo",
    licenseId: "CC-BY-SA-4.0",
    licenseName: "Creative Commons Attribution-ShareAlike 4.0 International",
    licenseUrl: "https://creativecommons.org/licenses/by-sa/4.0/",
    approvedAt: approveBody.approvedAt,
    fileSha256: imageSha256,
    changes: "Nenhuma",
  });

  // Public approved media endpoint serves the approved binary
  const publicMediaRes = await worker.fetch(new Request(expectedUrl), env);
  assert.equal(publicMediaRes.status, 200);
  assert.equal(publicMediaRes.headers.get("Content-Type"), "image/png");
  assert.equal(publicMediaRes.headers.get("X-Content-Type-Options"), "nosniff");
  assert.deepEqual(new Uint8Array(await publicMediaRes.arrayBuffer()), VALID_PNG);

  // Public status endpoint reflects approval and review note
  const statusRes = await worker.fetch(
    new Request(`https://contributions.biovision.test/v1/submissions/${submissionId}/status`),
    env
  );
  assert.equal(statusRes.status, 200);
  const statusBody = await statusRes.json();
  assert.equal(statusBody.status, "approved");
  assert.equal(statusBody.reviewNote, "Espécie e licença CC-BY-SA-4.0 conferidas.");

  // Re-approving returns 409 Conflict
  const secondApprove = await worker.fetch(
    buildJsonRequest(
      `https://contributions.biovision.test/v1/admin/contributions/${submissionId}/approve`,
      { reviewedBy: "Curadoria BioVision", reviewNote: "Duplicado" },
      { token: ADMIN_TOKEN }
    ),
    env
  );
  assert.equal(secondApprove.status, 409);
});

test("Admin approval respects PUBLIC_MEDIA_BASE_URL when configured", async () => {
  const env = makeEnv({
    PUBLIC_MEDIA_BASE_URL: "https://media.biovision.example/approved/",
  });

  const submitRes = await worker.fetch(buildContributionRequest(), env);
  assert.equal(submitRes.status, 201);
  const { submissionId } = await submitRes.json();

  const approveRes = await worker.fetch(
    buildJsonRequest(
      `https://contributions.biovision.test/v1/admin/contributions/${submissionId}/approve`,
      { reviewedBy: "Curadoria", reviewNote: "OK" },
      { token: ADMIN_TOKEN }
    ),
    env
  );
  assert.equal(approveRes.status, 200);
  const body = await approveRes.json();
  assert.equal(
    body.imageUrl,
    `https://media.biovision.example/approved/ramphastos_toco_imagem_${submissionId}.jpg`
  );
});

test("Admin rejection deletes pending binary (data minimization) and keeps manifest empty", async () => {
  const env = makeEnv();

  const submitRes = await worker.fetch(buildContributionRequest(), env);
  assert.equal(submitRes.status, 201);
  const { submissionId } = await submitRes.json();

  const rejectRes = await worker.fetch(
    buildJsonRequest(
      `https://contributions.biovision.test/v1/admin/contributions/${submissionId}/reject`,
      {
        reviewedBy: "Curadoria BioVision",
        reviewNote: "Imagem desfocada e espécie incompatível.",
      },
      { token: ADMIN_TOKEN }
    ),
    env
  );
  assert.equal(rejectRes.status, 200);
  const rejectBody = await rejectRes.json();
  assert.equal(rejectBody.status, "rejected");

  // Binary and pending metadata must be gone
  assert.ok(!env.CONTRIBUTIONS_BUCKET.store.has(`pending/media/${submissionId}.jpg`));
  assert.ok(!env.CONTRIBUTIONS_BUCKET.store.has(`pending/contributions/${submissionId}.json`));
  assert.ok(env.CONTRIBUTIONS_BUCKET.store.has(`reviewed/contributions/${submissionId}.json`));

  // Admin media endpoint confirms media was deleted
  const mediaRes = await worker.fetch(
    new Request(`https://contributions.biovision.test/v1/admin/contributions/${submissionId}/media`, {
      headers: { Authorization: `Bearer ${ADMIN_TOKEN}` },
    }),
    env
  );
  assert.equal(mediaRes.status, 404);

  // Manifest remains empty
  const manifestRes = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/approved-manifest.json"),
    env
  );
  const manifest = await manifestRes.json();
  assert.deepEqual(manifest.items, []);

  // Status reflects rejection
  const statusRes = await worker.fetch(
    new Request(`https://contributions.biovision.test/v1/submissions/${submissionId}/status`),
    env
  );
  const statusBody = await statusRes.json();
  assert.equal(statusBody.status, "rejected");
  assert.equal(statusBody.reviewNote, "Imagem desfocada e espécie incompatível.");
});

test("POST /v1/reports validates input and supports admin resolve and reject flows", async () => {
  const env = makeEnv();

  // Invalid report (http:// imageUrl) -> 400
  const badUrlRes = await worker.fetch(
    buildJsonRequest(
      "https://contributions.biovision.test/v1/reports",
      validReportPayload({ imageUrl: "http://insecure.example/photo.jpg" })
    ),
    env
  );
  assert.equal(badUrlRes.status, 400);

  // Invalid reason -> 400
  const badReasonRes = await worker.fetch(
    buildJsonRequest(
      "https://contributions.biovision.test/v1/reports",
      validReportPayload({ reason: "unknown_reason" })
    ),
    env
  );
  assert.equal(badReasonRes.status, 400);

  // Create two valid reports
  const r1Res = await worker.fetch(
    buildJsonRequest("https://contributions.biovision.test/v1/reports", validReportPayload()),
    env
  );
  assert.equal(r1Res.status, 201);
  const r1 = await r1Res.json();
  assert.match(r1.reportId, /^report_[0-9a-f-]+$/);
  assert.equal(r1.status, "pending_review");
  assert.equal(r1.message, "Relato registrado para análise da equipe.");

  const r2Res = await worker.fetch(
    buildJsonRequest(
      "https://contributions.biovision.test/v1/reports",
      validReportPayload({ reason: "copyright_or_takedown", imageSlot: "imagem" })
    ),
    env
  );
  assert.equal(r2Res.status, 201);
  const r2 = await r2Res.json();

  // Admin lists pending reports
  const pendingListRes = await worker.fetch(
    new Request("https://contributions.biovision.test/v1/admin/reports?status=pending_review", {
      headers: { Authorization: `Bearer ${ADMIN_TOKEN}` },
    }),
    env
  );
  assert.equal(pendingListRes.status, 200);
  const pendingList = await pendingListRes.json();
  assert.equal(pendingList.count, 2);

  // Resolve first report
  const resolveRes = await worker.fetch(
    buildJsonRequest(
      `https://contributions.biovision.test/v1/admin/reports/${r1.reportId}/resolve`,
      { reviewedBy: "Equipe Legal", reviewNote: "Crédito atualizado no inventário." },
      { token: ADMIN_TOKEN }
    ),
    env
  );
  assert.equal(resolveRes.status, 200);
  assert.equal((await resolveRes.json()).status, "resolved");

  // Reject second report
  const rejectRes = await worker.fetch(
    buildJsonRequest(
      `https://contributions.biovision.test/v1/admin/reports/${r2.reportId}/reject`,
      { reviewedBy: "Equipe Legal", reviewNote: "Licença CC-BY-4.0 validada e compatível." },
      { token: ADMIN_TOKEN }
    ),
    env
  );
  assert.equal(rejectRes.status, 200);
  assert.equal((await rejectRes.json()).status, "rejected");

  // Verify public status endpoint for both reports
  const s1 = await (
    await worker.fetch(new Request(`https://contributions.biovision.test/v1/submissions/${r1.reportId}/status`), env)
  ).json();
  assert.equal(s1.kind, "report");
  assert.equal(s1.status, "resolved");
  assert.equal(s1.reviewNote, "Crédito atualizado no inventário.");

  const s2 = await (
    await worker.fetch(new Request(`https://contributions.biovision.test/v1/submissions/${r2.reportId}/status`), env)
  ).json();
  assert.equal(s2.kind, "report");
  assert.equal(s2.status, "rejected");

  // Admin filtered listings match
  const resolvedList = await (
    await worker.fetch(
      new Request("https://contributions.biovision.test/v1/admin/reports?status=resolved", {
        headers: { Authorization: `Bearer ${ADMIN_TOKEN}` },
      }),
      env
    )
  ).json();
  assert.equal(resolvedList.count, 1);
  assert.equal(resolvedList.items[0].reportId, r1.reportId);

  const rejectedList = await (
    await worker.fetch(
      new Request("https://contributions.biovision.test/v1/admin/reports?status=rejected", {
        headers: { Authorization: `Bearer ${ADMIN_TOKEN}` },
      }),
      env
    )
  ).json();
  assert.equal(rejectedList.count, 1);
  assert.equal(rejectedList.items[0].reportId, r2.reportId);
});
