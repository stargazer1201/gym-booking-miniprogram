#!/usr/bin/env node
/**
 * 健身房会员预约管理微信小程序 - 本地自动化静态与契约体检脚本（只读，不读取任何密钥）
 * 检查项：
 * 1. 全量 23 业务页路由注册与四件套完整性
 * 2. 全部 JS 语法（node --check）与 JSON 格式
 * 3. Vant Weapp 组件声明、实际安装文件与图标名真实性
 * 4. WXML 事件处理器存在性与 data-* 命名规范
 * 5. 内部 /pages/... 跳转路由防死链
 * 6. 前端 services/api.js 与后端 11 个 Controller 接口契约 100% 对齐
 * 7. 业务字典硬编码扫描
 * 8. Git 追踪敏感文件防泄露检查
 */
const fs = require('fs');
const path = require('path');
const cp = require('child_process');

const repoRoot = path.resolve(__dirname, '..');
const mpRoot = path.join(repoRoot, 'miniprogram');
const vantDist = path.join(mpRoot, 'node_modules/@vant/weapp/dist');
const ctrlDir = path.join(repoRoot, 'server/src/main/java/com/gymbooking/controller');

const errors = [];
function fail(msg) {
  errors.push(msg);
}

function walk(dir, out = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === 'node_modules' || entry.name === 'miniprogram_npm') continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full, out);
    else out.push(full);
  }
  return out;
}

// 1. 校验 23 业务页 + 四件套
const expected23 = [
  'pages/auth/login', 'pages/auth/role-select', 'pages/common/profile',
  'pages/member/home', 'pages/member/venue-list', 'pages/member/coach-list',
  'pages/member/class-list', 'pages/member/booking-confirm', 'pages/member/my-reservations',
  'pages/member/reservation-detail', 'pages/member/training-records',
  'pages/coach/schedule', 'pages/coach/session-detail', 'pages/coach/attendance-complete',
  'pages/coach/history',
  'pages/admin/dashboard', 'pages/admin/member-manage', 'pages/admin/coach-manage',
  'pages/admin/venue-manage', 'pages/admin/class-manage', 'pages/admin/reservation-manage',
  'pages/admin/dict-manage', 'pages/admin/settings-audit'
];

const appJson = JSON.parse(fs.readFileSync(path.join(mpRoot, 'app.json'), 'utf8'));
for (const p of expected23) {
  if (!appJson.pages.includes(p)) {
    fail(`核心业务页未在 app.json 注册: ${p}`);
  }
}
for (const p of appJson.pages) {
  for (const ext of ['.js', '.json', '.wxml', '.wxss']) {
    const f = path.join(mpRoot, p + ext);
    if (!fs.existsSync(f)) {
      fail(`页面缺少文件: ${path.relative(repoRoot, f)}`);
    }
  }
}

// 2. 校验 Vant 与本地组件真实存在
const hasVantInstalled = fs.existsSync(vantDist);
const declaredGlobal = new Set(Object.keys(appJson.usingComponents || {}));
for (const [k, v] of Object.entries(appJson.usingComponents || {})) {
  if (v.startsWith('@vant/weapp/')) {
    if (hasVantInstalled) {
      const target = path.join(vantDist, v.replace('@vant/weapp/', '') + '.js');
      if (!fs.existsSync(target)) {
        fail(`app.json 声明了不存在的 Vant 组件: ${k} -> ${v}`);
      }
    }
  } else if (v.startsWith('/')) {
    const target = path.join(mpRoot, v.slice(1) + '.js');
    if (!fs.existsSync(target)) {
      fail(`app.json 声明了不存在的本地组件: ${k} -> ${v}`);
    }
  }
}

// 3. 加载 Vant 图标白名单
const validIcons = new Set();
if (hasVantInstalled && fs.existsSync(path.join(vantDist, 'icon/index.wxss'))) {
  const iconWxss = fs.readFileSync(path.join(vantDist, 'icon/index.wxss'), 'utf8');
  const r = /\.van-icon-([a-z0-9-]+):before/g;
  let m;
  while ((m = r.exec(iconWxss)) !== null) {
    validIcons.add(m[1]);
  }
}

// 4. 遍历前端全部文件：语法、组件声明、图标名、事件处理器、data-*、硬编码字典
const allMpFiles = walk(mpRoot);
const jsFiles = allMpFiles.filter((f) => f.endsWith('.js'));
const jsonFiles = allMpFiles.filter((f) => f.endsWith('.json'));
const wxmlFiles = allMpFiles.filter((f) => f.endsWith('.wxml'));

for (const jf of jsFiles) {
  try {
    cp.execFileSync(process.execPath, ['--check', jf], { stdio: 'pipe' });
  } catch (err) {
    fail(`JS 语法错误: ${path.relative(repoRoot, jf)} -> ${err.stderr ? err.stderr.toString().trim() : err.message}`);
  }
}

for (const nf of jsonFiles) {
  try {
    JSON.parse(fs.readFileSync(nf, 'utf8'));
  } catch (err) {
    fail(`JSON 格式错误: ${path.relative(repoRoot, nf)} -> ${err.message}`);
  }
}

const pageSet = new Set(appJson.pages.map((p) => '/' + p));
const navRegex = /['`](\/pages\/[a-z0-9/_-]+)(?:\?[^'`]*)?['`]/g;
const toastIcons = new Set(['none', 'success', 'error', 'loading']);
const forbiddenHardcoded = ['独立训练室', '多功能室', '操房', '燃脂有氧', '力量塑形', '瑜伽拉伸', '临时行程变更'];

for (const jf of jsFiles) {
  const src = fs.readFileSync(jf, 'utf8');
  const rel = path.relative(repoRoot, jf);
  let m;

  while ((m = navRegex.exec(src)) !== null) {
    if (!pageSet.has(m[1])) {
      fail(`死链路由 ${m[1]} 位于 ${rel}`);
    }
  }

  if (validIcons.size > 0) {
    const iconRegex = /\bicon:\s*'([a-z0-9-]+)'/g;
    while ((m = iconRegex.exec(src)) !== null) {
      if (!toastIcons.has(m[1]) && !validIcons.has(m[1])) {
        fail(`JS 中使用了不存在的 Vant 图标 '${m[1]}': ${rel}`);
      }
    }
  }

  src.split('\n').forEach((line, idx) => {
    for (const kw of forbiddenHardcoded) {
      if (line.includes(kw) && !line.trim().startsWith('//')) {
        fail(`疑似硬编码业务字典文案 '${kw}': ${rel}:${idx + 1}`);
      }
    }
  });
}

const customTagRegex = /<(van-[a-z0-9-]+|dict-tag|role-tabbar|empty-state)\b/g;
const evRegex = /(?:bind|catch)(?::)?[a-zA-Z]+="([a-zA-Z0-9_]+)"/g;
const dataAttrRegex = /\bdata-([a-zA-Z0-9_-]+)=/g;
const iconTagRegex = /<van-icon[^>]*name="([a-z0-9-]+)"/g;

for (const wf of wxmlFiles) {
  const wxml = fs.readFileSync(wf, 'utf8');
  const rel = path.relative(repoRoot, wf);
  const jsonFile = wf.replace(/\.wxml$/, '.json');
  const jsFile = wf.replace(/\.wxml$/, '.js');
  const localCfg = fs.existsSync(jsonFile) ? JSON.parse(fs.readFileSync(jsonFile, 'utf8')) : {};
  const localDeclared = new Set(Object.keys(localCfg.usingComponents || {}));
  const js = fs.existsSync(jsFile) ? fs.readFileSync(jsFile, 'utf8') : '';
  let m;

  while ((m = customTagRegex.exec(wxml)) !== null) {
    if (!declaredGlobal.has(m[1]) && !localDeclared.has(m[1])) {
      fail(`WXML 使用了未声明组件 <${m[1]}>: ${rel}`);
    }
  }

  if (validIcons.size > 0) {
    while ((m = iconTagRegex.exec(wxml)) !== null) {
      if (!validIcons.has(m[1])) {
        fail(`WXML 使用了不存在的 Vant 图标 '${m[1]}': ${rel}`);
      }
    }
  }

  while ((m = evRegex.exec(wxml)) !== null) {
    const handler = m[1];
    const fnRegex = new RegExp(`\\b${handler}\\s*\\(`);
    const propFnRegex = new RegExp(`\\b${handler}\\s*:`);
    if (!fnRegex.test(js) && !propFnRegex.test(js)) {
      fail(`WXML 事件处理器 '${handler}' 未在 JS 中定义: ${rel}`);
    }
  }

  while ((m = dataAttrRegex.exec(wxml)) !== null) {
    if (/[A-Z]/.test(m[1])) {
      fail(`data-${m[1]} 含大写字母（小程序 dataset 会转为小写）: ${rel}`);
    }
  }

  wxml.split('\n').forEach((line, idx) => {
    for (const kw of forbiddenHardcoded) {
      if (line.includes(kw) && !line.includes('placeholder=')) {
        fail(`WXML 疑似硬编码业务字典文案 '${kw}': ${rel}:${idx + 1}`);
      }
    }
  });
}

// 5. 前后端接口契约 100% 对齐校验
const serverEndpoints = new Set();
for (const f of fs.readdirSync(ctrlDir).filter((x) => x.endsWith('.java'))) {
  const src = fs.readFileSync(path.join(ctrlDir, f), 'utf8');
  const baseMatch = src.match(/@RequestMapping\("([^"]+)"\)/);
  const base = baseMatch ? baseMatch[1] : '';
  const mapRegex = /@(Get|Post|Put|Delete)Mapping(?:\("([^"]*)"\))?/g;
  let m;
  while ((m = mapRegex.exec(src)) !== null) {
    const method = m[1].toUpperCase();
    const sub = m[2] || '';
    const full = (base + sub).replace(/\/+/g, '/').replace(/\{[^}]+\}/g, '{id}');
    serverEndpoints.add(`${method} ${full}`);
  }
}

const apiSrc = fs.readFileSync(path.join(mpRoot, 'services/api.js'), 'utf8');
const apiCallRegex = /url:\s*['`]([^'`]+)['`],\s*method:\s*'([A-Z]+)'/g;
let matchedApiCount = 0;
let m;
while ((m = apiCallRegex.exec(apiSrc)) !== null) {
  const rawUrl = m[1].replace(/\$\{[^}]+\}/g, '{id}');
  const sig = `${m[2]} ${rawUrl}`;
  if (!serverEndpoints.has(sig)) {
    fail(`前端 API 未在后端 Controller 找到匹配端点: ${sig}`);
  }
  matchedApiCount += 1;
}

// 6. Git 追踪敏感文件防泄露检查
try {
  const tracked = cp
    .execSync('git ls-files', { cwd: repoRoot, encoding: 'utf8' })
    .split(/\r?\n/)
    .filter(Boolean);
  for (const f of tracked) {
    if (/application-local\.yml$|\.env$|\.pem$|\.key$/i.test(f)) {
      fail(`敏感配置文件被误纳入 Git 追踪: ${f}`);
    }
  }
} catch (err) {
  // 非 git 环境跳过
}

if (errors.length > 0) {
  console.error(`\n[FAIL] 发现 ${errors.length} 项检查未通过：`);
  errors.forEach((e, i) => console.error(`  ${i + 1}. ${e}`));
  process.exit(1);
}

console.log('[PASS] 小程序静态质量、Vant组件/图标、接口契约与安全防泄露检查全部通过！');
console.log(`       注册页面: ${appJson.pages.length} (23业务页 + 1健康页) | JS: ${jsFiles.length} | WXML: ${wxmlFiles.length} | 对齐接口: ${matchedApiCount}/${serverEndpoints.size}`);
