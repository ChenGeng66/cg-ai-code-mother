// ============================================================
// 工程项目构建服务（方案 18 4.2 / 4.3）
// 仅使用 Node 内置模块；运行在独立 builder 容器内（无密钥、无外网、无 uploads 卷）
//
// 接口：
//   POST /build   请求 JSON { jobId, appId, files: [{ path, content }] }
//                 响应 application/x-ndjson 流：
//                   {"type":"log","line":"..."}
//                   {"type":"result","ok":true,"files":[{"path","contentBase64"}],"fileCount":N,"totalBytes":N}
//                   {"type":"result","ok":false,"exitCode":1,"error":"...","files":[]}
//   GET  /healthz 健康检查
//
// 构建命令固定 `npm run build`（等价 vite build）；工作目录内 node_modules 符号链接指向
// 镜像构建期预装的依赖目录，运行期不执行 npm install（无需外网）。
// ============================================================
import http from 'node:http';
import fs from 'node:fs';
import fsp from 'node:fs/promises';
import path from 'node:path';
import { spawn } from 'node:child_process';

const PORT = Number(process.env.PORT || 3002);
const TEMPLATE_NODE_MODULES = process.env.TEMPLATE_NODE_MODULES || '/opt/vue-template/node_modules';
const BUILD_ROOT = process.env.BUILD_ROOT || '/tmp/builds';
const BUILD_TIMEOUT_MS = Number(process.env.BUILD_TIMEOUT_MS || 120000);
const MAX_CONCURRENT = Number(process.env.MAX_CONCURRENT || 2);
const MAX_FILES = Number(process.env.MAX_FILES || 200);
const MAX_FILE_BYTES = Number(process.env.MAX_FILE_BYTES || 10 * 1024 * 1024);
const MAX_REQUEST_BYTES = Number(process.env.MAX_REQUEST_BYTES || 20 * 1024 * 1024);
const MAX_RESULT_BYTES = Number(process.env.MAX_RESULT_BYTES || 30 * 1024 * 1024);
const MAX_LINE_LENGTH = 20000;

class BuildError extends Error {
  constructor(message, status = 400) {
    super(message);
    this.status = status;
  }
}

let activeBuilds = 0;

function sendJson(res, status, obj) {
  if (res.headersSent || res.writableEnded) {
    return;
  }
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
  });
  res.end(body);
}

function readJsonBody(req, maxBytes) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    let rejected = false;
    req.on('data', (chunk) => {
      if (rejected) {
        return;
      }
      size += chunk.length;
      if (size > maxBytes) {
        rejected = true;
        reject(new BuildError('请求体过大', 413));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (rejected) {
        return;
      }
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString('utf8')));
      } catch (e) {
        reject(new BuildError('请求体不是合法 JSON'));
      }
    });
    req.on('error', (e) => {
      if (!rejected) {
        reject(new BuildError('读取请求失败: ' + e.message));
      }
    });
  });
}

function sanitizeJobId(raw) {
  if (typeof raw !== 'string' || !/^[A-Za-z0-9_-]{1,64}$/.test(raw)) {
    throw new BuildError('非法 jobId');
  }
  return raw;
}

/** 归一化并校验输入文件相对路径：拒绝绝对路径、盘符、隐藏项、..、node_modules / dist */
function sanitizeRelative(raw) {
  if (typeof raw !== 'string') {
    throw new BuildError('文件路径非法');
  }
  const s = raw.trim().replace(/\\/g, '/');
  if (!s || s.startsWith('/') || s.includes(':') || s.includes('\0')) {
    throw new BuildError(`非法文件路径: ${raw}`);
  }
  const parts = s.split('/');
  for (const part of parts) {
    if (!part || part === '.' || part === '..' || part.startsWith('.')) {
      throw new BuildError(`非法文件路径: ${raw}`);
    }
    if (part === 'node_modules' || part === 'dist') {
      throw new BuildError(`禁止写入目录 ${part}: ${raw}`);
    }
  }
  if (s.length > 200) {
    throw new BuildError(`文件路径过长: ${raw}`);
  }
  return parts.join('/');
}

function normalizeInputFiles(files) {
  if (!Array.isArray(files) || files.length === 0) {
    throw new BuildError('files 不能为空');
  }
  if (files.length > MAX_FILES) {
    throw new BuildError(`源码文件数超过上限 ${MAX_FILES}`);
  }
  const result = [];
  let totalBytes = 0;
  for (const file of files) {
    if (!file || typeof file !== 'object') {
      throw new BuildError('文件项格式非法');
    }
    const rel = sanitizeRelative(file.path);
    if (typeof file.content !== 'string') {
      throw new BuildError(`文件内容必须是字符串: ${rel}`);
    }
    const bytes = Buffer.byteLength(file.content, 'utf8');
    if (bytes > MAX_FILE_BYTES) {
      throw new BuildError(`单文件超过大小上限: ${rel}`);
    }
    totalBytes += bytes;
    if (totalBytes > MAX_REQUEST_BYTES) {
      throw new BuildError('源码总大小超过上限');
    }
    result.push({ path: rel, content: file.content });
  }
  return result;
}

function limitLine(line) {
  const text = String(line == null ? '' : line);
  return text.length > MAX_LINE_LENGTH ? text.slice(0, MAX_LINE_LENGTH) + '…（已截断）' : text;
}

/** 按行切分流，回调每条日志行 */
function pipeLines(stream, onLine) {
  if (!stream) {
    return;
  }
  let buf = '';
  stream.setEncoding('utf8');
  stream.on('data', (chunk) => {
    buf += chunk;
    let idx;
    while ((idx = buf.indexOf('\n')) >= 0) {
      let line = buf.slice(0, idx);
      buf = buf.slice(idx + 1);
      if (line.endsWith('\r')) {
        line = line.slice(0, -1);
      }
      onLine(line);
    }
    if (buf.length > MAX_LINE_LENGTH) {
      onLine(buf);
      buf = '';
    }
  });
  stream.on('end', () => {
    if (buf.length > 0) {
      onLine(buf);
      buf = '';
    }
  });
}

function killTree(child) {
  if (!child || child.exitCode !== null) {
    return;
  }
  try {
    if (process.platform !== 'win32' && child.pid) {
      // detached 启动的子进程自成进程组，负 pid 强杀整个进程组，避免僵尸进程占资源
      process.kill(-child.pid, 'SIGKILL');
      return;
    }
  } catch (e) {
    // 进程组不存在时降级为直接 kill
  }
  try {
    child.kill('SIGKILL');
  } catch (e) {
    // 忽略
  }
}

/** 执行 `npm run build`，返回 { ok, exitCode, error } */
function runBuild(buildDir, onLog, registerChild) {
  return new Promise((resolve) => {
    const child = spawn('npm', ['run', 'build'], {
      cwd: buildDir,
      env: {
        ...process.env,
        NODE_ENV: 'production',
        HOME: '/tmp',
        npm_config_cache: '/tmp/.npm',
        npm_config_update_notifier: 'false',
      },
      detached: process.platform !== 'win32',
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    registerChild(child);
    let settled = false;
    const timeoutSeconds = Math.round(BUILD_TIMEOUT_MS / 1000);
    const finish = (result) => {
      if (settled) {
        return;
      }
      settled = true;
      clearTimeout(timer);
      resolve(result);
    };
    const timer = setTimeout(() => {
      onLog(`[builder] 构建超时（超过 ${timeoutSeconds} 秒），已终止构建进程`);
      killTree(child);
      finish({ ok: false, error: `构建超时（超过 ${timeoutSeconds} 秒）` });
    }, BUILD_TIMEOUT_MS);

    pipeLines(child.stdout, onLog);
    pipeLines(child.stderr, onLog);
    child.on('error', (err) => {
      onLog(`[builder] 启动构建进程失败: ${err.message}`);
      finish({ ok: false, error: `启动构建进程失败: ${err.message}` });
    });
    child.on('close', (code, signal) => {
      if (settled) {
        return;
      }
      if (code === 0) {
        finish({ ok: true });
      } else if (signal) {
        finish({ ok: false, exitCode: null, error: `构建进程被信号终止: ${signal}` });
      } else {
        finish({ ok: false, exitCode: code, error: `构建命令退出码 ${code}` });
      }
    });
  });
}

/** 收集 dist 产物：仅普通文件、拒绝符号链接与隐藏文件，校验数量/单文件/总大小上限 */
async function collectDist(buildDir) {
  const distDir = path.join(buildDir, 'dist');
  if (!fs.existsSync(distDir)) {
    throw new BuildError('构建产物目录 dist 不存在');
  }
  const files = [];
  let totalBytes = 0;
  const walk = async (dir) => {
    const entries = await fsp.readdir(dir, { withFileTypes: true });
    entries.sort((a, b) => a.name.localeCompare(b.name));
    for (const entry of entries) {
      if (entry.name.startsWith('.')) {
        continue;
      }
      const full = path.join(dir, entry.name);
      const stat = await fsp.lstat(full);
      const rel = path.relative(distDir, full).split(path.sep).join('/');
      if (stat.isSymbolicLink()) {
        throw new BuildError(`构建产物包含符号链接: ${rel}`);
      }
      if (stat.isDirectory()) {
        await walk(full);
        continue;
      }
      if (!stat.isFile()) {
        continue;
      }
      if (rel.startsWith('..') || rel.includes('\0')) {
        throw new BuildError(`构建产物路径非法: ${rel}`);
      }
      if (files.length + 1 > MAX_FILES) {
        throw new BuildError(`构建产物文件数超过上限 ${MAX_FILES}`);
      }
      if (stat.size > MAX_FILE_BYTES) {
        throw new BuildError(`构建产物单文件超过大小上限: ${rel}`);
      }
      totalBytes += stat.size;
      if (totalBytes > MAX_RESULT_BYTES) {
        throw new BuildError('构建产物总大小超过上限');
      }
      const buf = await fsp.readFile(full);
      files.push({ path: rel, contentBase64: buf.toString('base64') });
    }
  };
  await walk(distDir);
  if (!files.some((f) => f.path === 'index.html')) {
    throw new BuildError('构建产物缺少 index.html');
  }
  return { files, fileCount: files.length, totalBytes };
}

async function handleBuild(req, res) {
  if (activeBuilds >= MAX_CONCURRENT) {
    sendJson(res, 503, { error: '构建服务繁忙，请稍后再试' });
    return;
  }
  activeBuilds++;
  let child = null;
  let buildDir = null;
  let done = false;
  const send = (obj) => {
    if (res.writableEnded || res.destroyed) {
      return;
    }
    try {
      res.write(JSON.stringify(obj) + '\n');
    } catch (e) {
      // 连接已断开：忽略写失败，由 close 回调终止构建进程
    }
  };
  // 客户端（后端）断开：终止正在执行的构建，避免空耗资源
  res.on('close', () => {
    if (!done) {
      killTree(child);
    }
  });

  try {
    const body = await readJsonBody(req, MAX_REQUEST_BYTES);
    const jobId = sanitizeJobId(body && body.jobId);
    const files = normalizeInputFiles(body && body.files);

    res.writeHead(200, {
      'Content-Type': 'application/x-ndjson; charset=utf-8',
      'Cache-Control': 'no-cache',
      'X-Accel-Buffering': 'no',
    });
    if (typeof res.flushHeaders === 'function') {
      res.flushHeaders();
    }

    if (!fs.existsSync(TEMPLATE_NODE_MODULES)) {
      throw new BuildError('构建环境缺少预装依赖，请检查 builder 镜像');
    }

    await fsp.mkdir(BUILD_ROOT, { recursive: true });
    buildDir = path.join(BUILD_ROOT, jobId);
    await fsp.rm(buildDir, { recursive: true, force: true });
    await fsp.mkdir(buildDir, { recursive: true });
    for (const file of files) {
      const target = path.join(buildDir, file.path);
      if (!target.startsWith(buildDir + path.sep)) {
        throw new BuildError(`文件路径越界: ${file.path}`);
      }
      await fsp.mkdir(path.dirname(target), { recursive: true });
      await fsp.writeFile(target, file.content, 'utf8');
    }
    // 预装依赖符号链接：构建期不跑 npm install
    await fsp.symlink(TEMPLATE_NODE_MODULES, path.join(buildDir, 'node_modules'), 'dir');

    send({ type: 'log', line: `[builder] 准备构建目录完成，源码文件 ${files.length} 个` });
    send({ type: 'log', line: `[builder] 使用预装依赖 ${TEMPLATE_NODE_MODULES}` });
    send({ type: 'log', line: '[builder] 执行 npm run build（vite build）' });

    const result = await runBuild(
      buildDir,
      (line) => send({ type: 'log', line: limitLine(line) }),
      (c) => {
        child = c;
      },
    );

    if (!result.ok) {
      send({ type: 'log', line: `[builder] 构建失败：${result.error}` });
      send({
        type: 'result',
        ok: false,
        exitCode: result.exitCode ?? null,
        error: result.error,
        files: [],
      });
      return;
    }

    const artifacts = await collectDist(buildDir);
    send({ type: 'log', line: `[builder] 构建成功，产物文件 ${artifacts.fileCount} 个，共 ${artifacts.totalBytes} 字节` });
    send({
      type: 'result',
      ok: true,
      files: artifacts.files,
      fileCount: artifacts.fileCount,
      totalBytes: artifacts.totalBytes,
    });
  } catch (e) {
    const isBuildError = e instanceof BuildError;
    const message = isBuildError ? e.message : `构建服务内部错误: ${e && e.message ? e.message : e}`;
    if (!res.headersSent) {
      sendJson(res, isBuildError ? e.status : 500, { error: message });
    } else {
      send({ type: 'log', line: `[builder] ${message}` });
      send({ type: 'result', ok: false, error: message, files: [] });
    }
  } finally {
    done = true;
    killTree(child);
    if (buildDir) {
      await fsp.rm(buildDir, { recursive: true, force: true }).catch(() => {});
    }
    activeBuilds = Math.max(0, activeBuilds - 1);
    if (!res.writableEnded) {
      try {
        res.end();
      } catch (e) {
        // 忽略
      }
    }
  }
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url || '/', 'http://localhost');
  if (url.pathname === '/healthz') {
    if (req.method !== 'GET') {
      sendJson(res, 405, { error: '方法不允许' });
      return;
    }
    sendJson(res, 200, {
      ok: true,
      activeBuilds,
      maxConcurrent: MAX_CONCURRENT,
      templateReady: fs.existsSync(TEMPLATE_NODE_MODULES),
    });
    return;
  }
  if (url.pathname === '/build') {
    if (req.method !== 'POST') {
      sendJson(res, 405, { error: '方法不允许' });
      return;
    }
    handleBuild(req, res).catch((e) => {
      // handleBuild 内部已兜底；此处仅作最后防线，避免未捕获异常导致进程退出
      if (!res.headersSent) {
        sendJson(res, 500, { error: '构建服务内部错误' });
      } else if (!res.writableEnded) {
        try {
          res.end();
        } catch (e2) {
          // 忽略
        }
      }
    });
    return;
  }
  sendJson(res, 404, { error: 'Not Found' });
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`[builder] listening on :${PORT}, templateNodeModules=${TEMPLATE_NODE_MODULES}, maxConcurrent=${MAX_CONCURRENT}`);
});
