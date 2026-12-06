import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = __dirname;
const PORT = 3000;

const APK_PATH = path.join(ROOT, 'app/build/outputs/apk/debug/app-debug.apk');
const LINT_REPORT_PATH = path.join(ROOT, 'app/build/reports/lint-results-debug.html');
const TEST_RESULTS_DIR = path.join(ROOT, 'app/build/test-results/testDebugUnitTest');
const GRADLE_APP_PATH = path.join(ROOT, 'app/build.gradle.kts');
const MAIN_SRC_ROOT = path.resolve(ROOT, 'app/src');
const PUBLIC_INDEX = path.join(ROOT, 'public/index.html');

const FEATURED_SOURCES = [
  { id: 'enforcer', label: 'CapabilityAccessGate.kt', path: 'main/java/com/lamsa/agent/policy/CapabilityAccessGate.kt', group: 'Security & Policy' },
  { id: 'weather', label: 'OpenMeteoWeatherTool.kt', path: 'main/java/com/lamsa/agent/tools/OpenMeteoWeatherTool.kt', group: 'Security & Policy' },
  { id: 'thinking', label: 'ThinkingStreamParser.kt', path: 'main/java/com/lamsa/agent/model/ThinkingStreamParser.kt', group: 'Streaming & Multi-API' },
  { id: 'multiapi', label: 'UnifiedMultiApiEngine.kt', path: 'main/java/com/lamsa/agent/model/UnifiedMultiApiEngine.kt', group: 'Streaming & Multi-API' },
  { id: 'mcp', label: 'MassiveMcpCatalog.kt', path: 'main/java/com/lamsa/agent/mcp/MassiveMcpCatalog.kt', group: 'MCP & Documents' },
  { id: 'drive', label: 'GoogleDriveBackupAndMcp.kt', path: 'main/java/com/lamsa/agent/connectors/GoogleDriveBackupAndMcp.kt', group: 'MCP & Documents' },
  { id: 'docs', label: 'DocumentFormatTool.kt', path: 'main/java/com/lamsa/agent/tools/DocumentFormatTool.kt', group: 'MCP & Documents' },
  { id: 'crypto', label: 'PortableBackupCrypto.kt', path: 'main/java/com/lamsa/agent/security/PortableBackupCrypto.kt', group: 'Backup & Sync' },
  { id: 'sync', label: 'AutoSyncManager.kt', path: 'main/java/com/lamsa/agent/sync/AutoSyncManager.kt', group: 'Backup & Sync' },
  { id: 'media', label: 'MediaDownloadTool.kt', path: 'main/java/com/lamsa/agent/tools/MediaDownloadTool.kt', group: 'Media & Multimodal' },
  { id: 'multimodal', label: 'MultimodalAndPathAccessEngine.kt', path: 'main/java/com/lamsa/agent/files/MultimodalAndPathAccessEngine.kt', group: 'Media & Multimodal' },
  { id: 'skills', label: 'GitHubSkillSourceRegistry.kt', path: 'main/java/com/lamsa/agent/skills/GitHubSkillSourceRegistry.kt', group: 'Skills & Control' },
  { id: 'slash', label: 'DynamicSlashCommandRegistry.kt', path: 'main/java/com/lamsa/agent/skills/DynamicSlashCommandRegistry.kt', group: 'Skills & Control' },
  { id: 'router', label: 'SixLevelInteractionRouter.kt', path: 'main/java/com/lamsa/agent/control/SixLevelInteractionRouter.kt', group: 'Skills & Control' },
];

let cachedApkHash = { mtimeMs: 0, size: 0, sha256: null };

function getApkInfo() {
  if (!fs.existsSync(APK_PATH)) {
    return { exists: false, sizeBytes: 0, updatedAt: null, sha256: null, relativePath: 'app/build/outputs/apk/debug/app-debug.apk' };
  }
  const stat = fs.statSync(APK_PATH);
  if (cachedApkHash.mtimeMs !== stat.mtimeMs || cachedApkHash.size !== stat.size) {
    const hash = crypto.createHash('sha256');
    hash.update(fs.readFileSync(APK_PATH));
    cachedApkHash = { mtimeMs: stat.mtimeMs, size: stat.size, sha256: hash.digest('hex') };
  }
  return {
    exists: true,
    sizeBytes: stat.size,
    updatedAt: stat.mtime.toISOString(),
    sha256: cachedApkHash.sha256,
    relativePath: 'app/build/outputs/apk/debug/app-debug.apk',
  };
}

function parseGradleConfig() {
  const defaults = {
    namespace: 'com.lamsa.agent',
    applicationId: 'com.lamsa.mobile',
    compileSdk: 37,
    minSdk: 30,
    targetSdk: 36,
    versionCode: 9,
    versionName: '0.1.0',
  };
  if (!fs.existsSync(GRADLE_APP_PATH)) return defaults;
  const text = fs.readFileSync(GRADLE_APP_PATH, 'utf8');
  const matchStr = (key, fallback) => {
    const m = text.match(new RegExp(`${key}\\s*=\\s*"([^"]+)"`));
    return m ? m[1] : fallback;
  };
  const matchInt = (key, fallback) => {
    const m = text.match(new RegExp(`${key}\\s*=\\s*(\\d+)`));
    return m ? Number.parseInt(m[1], 10) : fallback;
  };
  return {
    namespace: matchStr('namespace', defaults.namespace),
    applicationId: matchStr('applicationId', defaults.applicationId),
    compileSdk: matchInt('compileSdk', defaults.compileSdk),
    minSdk: matchInt('minSdk', defaults.minSdk),
    targetSdk: matchInt('targetSdk', defaults.targetSdk),
    versionCode: matchInt('versionCode', defaults.versionCode),
    versionName: matchStr('versionName', defaults.versionName),
  };
}

function parseUnitTestSuites() {
  if (!fs.existsSync(TEST_RESULTS_DIR)) return [];
  const files = fs.readdirSync(TEST_RESULTS_DIR).filter((f) => f.startsWith('TEST-') && f.endsWith('.xml')).sort();
  const suites = [];
  for (const file of files) {
    const xml = fs.readFileSync(path.join(TEST_RESULTS_DIR, file), 'utf8');
    const tagMatch = xml.match(/<testsuite\b([^>]+)>/);
    if (!tagMatch) continue;
    const attrs = tagMatch[1];
    const readAttr = (name) => {
      const m = attrs.match(new RegExp(`${name}="([^"]*)"`));
      return m ? m[1] : '';
    };
    const fullName = readAttr('name');
    suites.push({
      name: fullName.split('.').pop() || fullName,
      packageName: fullName.includes('.') ? fullName.slice(0, fullName.lastIndexOf('.')) : '',
      tests: Number.parseInt(readAttr('tests') || '0', 10),
      failures: Number.parseInt(readAttr('failures') || '0', 10),
      errors: Number.parseInt(readAttr('errors') || '0', 10),
      skipped: Number.parseInt(readAttr('skipped') || '0', 10),
      timeSec: Number.parseFloat(readAttr('time') || '0'),
      timestamp: readAttr('timestamp'),
    });
  }
  return suites;
}

function countFiles(dir, ext) {
  if (!fs.existsSync(dir)) return 0;
  let count = 0;
  const stack = [dir];
  while (stack.length > 0) {
    const current = stack.pop();
    for (const entry of fs.readdirSync(current, { withFileTypes: true })) {
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) stack.push(full);
      else if (entry.isFile() && entry.name.endsWith(ext)) count += 1;
    }
  }
  return count;
}

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

const server = http.createServer((req, res) => {
  const parsedUrl = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  const pathname = parsedUrl.pathname;

  if (pathname === '/health') {
    return sendJson(res, 200, { ok: true, service: 'lamsa-workspace-console' });
  }

  if (pathname === '/api/workspace') {
    const suites = parseUnitTestSuites();
    const totalTests = suites.reduce((acc, s) => acc + s.tests, 0);
    const totalFailures = suites.reduce((acc, s) => acc + s.failures + s.errors, 0);
    const totalDurationSec = Number(suites.reduce((acc, s) => acc + s.timeSec, 0).toFixed(3));
    return sendJson(res, 200, {
      android: parseGradleConfig(),
      apk: getApkInfo(),
      lintReportAvailable: fs.existsSync(LINT_REPORT_PATH),
      counts: {
        mainKotlinFiles: countFiles(path.join(ROOT, 'app/src/main/java'), '.kt'),
        testKotlinFiles: countFiles(path.join(ROOT, 'app/src/test/java'), '.kt'),
        testSuites: suites.length,
        totalTests,
        totalFailures,
        totalDurationSec,
      },
      suites,
      featuredSources: FEATURED_SOURCES.filter((item) => fs.existsSync(path.join(MAIN_SRC_ROOT, item.path))),
    });
  }

  if (pathname === '/api/source') {
    const rel = parsedUrl.searchParams.get('path') || '';
    if (!rel || rel.includes('\0') || (!rel.endsWith('.kt') && !rel.endsWith('.xml'))) {
      return sendJson(res, 400, { error: 'Invalid source path.' });
    }
    const resolved = path.resolve(MAIN_SRC_ROOT, rel);
    if (!resolved.startsWith(MAIN_SRC_ROOT + path.sep) || !fs.existsSync(resolved)) {
      return sendJson(res, 404, { error: 'Source file not found.' });
    }
    const content = fs.readFileSync(resolved, 'utf8');
    return sendJson(res, 200, {
      path: `app/src/${rel}`,
      lines: content.split('\n').length,
      content,
    });
  }

  if (pathname === '/api/download/apk') {
    if (!fs.existsSync(APK_PATH)) {
      return sendJson(res, 404, { error: 'APK not built yet. Run ./gradlew assembleDebug.' });
    }
    const stat = fs.statSync(APK_PATH);
    res.writeHead(200, {
      'Content-Type': 'application/vnd.android.package-archive',
      'Content-Length': String(stat.size),
      'Content-Disposition': 'attachment; filename="lamsa-debug.apk"',
      'Cache-Control': 'no-store',
    });
    fs.createReadStream(APK_PATH).pipe(res);
    return;
  }

  if (pathname === '/api/lint-report') {
    if (!fs.existsSync(LINT_REPORT_PATH)) {
      return sendJson(res, 404, { error: 'Lint report not found.' });
    }
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    fs.createReadStream(LINT_REPORT_PATH).pipe(res);
    return;
  }

  if (pathname === '/' || pathname === '/index.html') {
    if (!fs.existsSync(PUBLIC_INDEX)) {
      res.writeHead(500, { 'Content-Type': 'text/plain; charset=utf-8' });
      res.end('public/index.html missing');
      return;
    }
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
    fs.createReadStream(PUBLIC_INDEX).pipe(res);
    return;
  }

  res.writeHead(404, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify({ error: 'Not found' }));
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`Lamsa Android Workspace Console listening on http://0.0.0.0:${PORT}`);
});
