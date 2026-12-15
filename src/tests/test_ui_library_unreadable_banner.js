const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const root = path.resolve(__dirname, '..');
const index = fs.readFileSync(path.join(root, 'app/ui/index.html'), 'utf8');
const app = fs.readFileSync(path.join(root, 'app/ui/app.js'), 'utf8').replace(/\r\n/g, '\n');
const css = fs.readFileSync(path.join(root, 'app/ui/app.css'), 'utf8');

const BANNER_TEXT = (count) => `${count} 首歌曲文件当前不可读，请确认应用中心『可访问文件』已授权音乐目录，并在文件管理器中修复文件权限后重新扫描`;

assert.match(index, /id="libraryUnreadableBanner"/, 'the library view must expose an unreadable-file banner');
assert.match(index, /id="libraryUnreadableBannerText"/, 'the banner must have a dedicated text node');
assert.match(index, /id="libraryUnreadableBanner"[^>]*role="status"/, 'the banner must be announced as a status');
assert.match(index, /id="libraryUnreadableBanner"[^>]*aria-live="polite"/, 'the banner must be polite live region');
assert.match(index, /id="libraryUnreadableBanner"[^>]*hidden/, 'the banner must start hidden');
assert.match(app, /unreadable_count/, 'the UI must read the scanner unreadable count');
assert.match(app, /应用中心『可访问文件』/, 'the banner must point at the App Center file permission');
assert.match(app, /文件管理器中修复文件权限后重新扫描/, 'the banner must name the repair step');
assert.match(css, /\.library-unreadable-banner/, 'the banner must have its own layout style');
assert.match(css, /\.library-unreadable-banner\[hidden\]\{display:none\}/, 'hidden must win over the banner flex layout');

function fn(name) {
  const match = app.match(new RegExp('^(?:async )?function ' + name + '\\([^]*?^}', 'm'));
  assert.ok(match, name + ' must be extractable');
  return match[0];
}

const nodes = Object.fromEntries([
  'libraryLoadError', 'libraryLoadErrorText', 'libraryLoadError',
  'libraryUnreadableBanner', 'libraryUnreadableBannerText',
  'allCount', 'dsdCount', 'recentCount', 'serverPortValue', 'emptyText',
].map(id => [id, {hidden: true, textContent: ''}]));
const context = {
  state: {libraryStatus: null, libraryLoadError: '', view: 'all', pageItems: []},
  $: id => nodes[id],
  renderLibraryHealth() {},
  applyLibraryCapabilities() {},
  libraryCount: value => value || 0,
  scanProgressText: () => '',
  currentQueryText: () => '',
  setTextContentIfChanged(node, value) {if (node) node.textContent = String(value ?? '');},
};
vm.createContext(context);
vm.runInContext(fn('updateLibraryStatusDecorations'), context);

context.state.libraryStatus = {library_path: '/vol1/music', library_paths: ['/vol1/music'], count: 10};
context.updateLibraryStatusDecorations();
assert.equal(nodes.libraryUnreadableBanner.hidden, true, 'zero unreadable tracks keeps the banner hidden');
assert.equal(nodes.libraryUnreadableBannerText.textContent, '', 'zero unreadable tracks leaves no stale text');

context.state.libraryStatus = {library_path: '/vol1/music', library_paths: ['/vol1/music'], count: 10, unreadable_count: 117};
context.updateLibraryStatusDecorations();
assert.equal(nodes.libraryUnreadableBanner.hidden, false, 'unreadable tracks must show the banner');
assert.equal(nodes.libraryUnreadableBannerText.textContent, BANNER_TEXT(117), 'the banner must carry the count and repair guidance');

context.updateLibraryStatusDecorations();
assert.equal(nodes.libraryUnreadableBannerText.textContent, BANNER_TEXT(117), 'the polling refresh must be idempotent');

context.state.libraryStatus = {library_path: '/vol1/music', library_paths: ['/vol1/music'], count: 10, unreadable_count: 0};
context.updateLibraryStatusDecorations();
assert.equal(nodes.libraryUnreadableBanner.hidden, true, 'fixing the permissions must hide the banner on the next poll');
assert.equal(nodes.libraryUnreadableBannerText.textContent, '', 'hiding the banner must clear its text');

for (const bad of [undefined, null, 'many', -3, NaN, Infinity]) {
  context.state.libraryStatus = {library_path: '/vol1/music', library_paths: ['/vol1/music'], count: 10, unreadable_count: bad};
  context.updateLibraryStatusDecorations();
  assert.equal(nodes.libraryUnreadableBanner.hidden, true, `malformed count ${String(bad)} must not show the banner`);
}

// The settings health card must also report the problem instead of "目录正常".
const healthToggles = [];
const healthNodes = Object.fromEntries(['libraryHealth', 'libraryHealthStatus', 'libraryHealthPath', 'libraryHealthCount', 'libraryHealthLastScan', 'libraryHealthDetail', 'libraryScanNowBtn'].map(id => [id, {classList: {toggle(name, value) { healthToggles.push([id, name, value]); }}, textContent: '', disabled: false}]));
const healthContext = {
  state: {libraryStatus: null},
  $: id => healthNodes[id],
  displayText: String,
  scanProgressText: () => '',
  setTextContentIfChanged(node, value) {if (node) node.textContent = String(value ?? '');},
};
vm.createContext(healthContext);
vm.runInContext(fn('renderLibraryHealth'), healthContext);
healthContext.state.libraryStatus = {
  library_path: '/vol1/music', library_paths: ['/vol1/music'],
  roots: [{path: '/vol1/music', allowed: true, exists: true, is_dir: true, readable: true}],
  exists: true, is_dir: true, readable: true, count: 118, unreadable_count: 117,
};
healthContext.renderLibraryHealth();
assert.equal(healthNodes.libraryHealthStatus.textContent, '117 首歌曲不可读');
assert.match(healthNodes.libraryHealthDetail.textContent, /117 首歌曲文件当前不可读/);
assert.equal(healthToggles.filter(([id, name]) => id === 'libraryHealth' && name === 'is-error').map(([, , value]) => value).at(-1), true);

healthContext.state.libraryStatus = {...healthContext.state.libraryStatus, unreadable_count: 0};
healthContext.renderLibraryHealth();
assert.equal(healthNodes.libraryHealthStatus.textContent, '目录正常');
assert.doesNotMatch(healthNodes.libraryHealthDetail.textContent, /不可读/);

console.log('Library unreadable banner checks passed');
