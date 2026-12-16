// Re-implements the web app's crypto by running ITS OWN code (extracted verbatim from index.html)
// under Node 20+. Used to generate fixtures and to drive the interop peer.
const fs = require('fs'), vm = require('vm');
const html = fs.readFileSync(process.argv[2] || process.env.ALIEN_HTML, 'utf8').split('\n');
// bundled ML-KEM (the page's first <script> with MLKEM)
const win = { }; vm.runInNewContext(html.find(l => l.includes('window.MLKEM=')).replace(/^<script>/, ''), { window: win, crypto: globalThis.crypto, TextEncoder, TextDecoder, Uint8Array });
const MLKEM = win.MLKEM;
// app script = last <script> body
const start = html.findIndex(l => l.trim() === "'use strict';" ) ;
const app = html.slice(start, html.findIndex((l, i) => i > start && l.trim() === '</script>')).join('\n');
const pick = (name) => { const m = app.match(new RegExp('^(?:async function\\*? |const |function )' + name + '\\b[^\\n]*(?:\\n(?! ?(?:async function|function|const|let|/\\*)).*)*', 'm')); if (!m) throw new Error('missing ' + name); return m[0]; };
const names = ['cat','hex','unhex','b64','unb64','rand','G','gEnc','gDec','isG','pack','unpack','isHex','kdf','sealB','seal','openB','open','OA','pem','unpem','chunks','catA','safeName'];
let code = "const te=new TextEncoder(),td=new TextDecoder();const st={get:()=>null};class E extends Error{};const fail=(k)=>{throw new E(k)};const TT=k=>k;\n";
// Pull the few helper definitions verbatim by line prefix.
const lines = app.split('\n');
const take = (re) => { const l = lines.find(x => re.test(x)); if (!l) throw new Error('no line ' + re); return l; };
code += [
  /^const cat=/, /^const hex=/, /^const b64=/, /^const unb64=/, /^const G=\[/, /^const gEnc=/, /^const gDec=/, /^const isG=/,
  /^const pack=/, /^const unpack=/, /^const isHex=/, /^const kdf=/, /^async function sealB/, /^const seal=/, /^async function openB/, /^async function open\(/,
  /^const OA=/, /^const pem=/, /^const unpem=/, /^const catA=/, /^const CT=/, /^const crc=/
].map(take).join('\n').replace(/\$\('key'\)/g, 'null');
code += '\nconst fmap={cat,hex,unhex,b64,unb64,rand,gEnc,gDec,pack,unpack,isHex,kdf,sealB,seal,openB,open,OA,pem,unpem,catA,G};';
const ctx = { crypto: globalThis.crypto, TextEncoder, TextDecoder, Uint8Array, btoa, atob, console, Error };
vm.createContext(ctx);
vm.runInContext(code.replace('const fmap=', 'globalThis.fmap='), ctx);
const W = ctx.fmap; W.MLKEM = MLKEM;
// ALF2 writer: body copied from fEncOne2 (put/chunks logic) operating on Uint8Array input.
W.alf2 = async function (name, data, mode, secretOrPub, compress) {
  const te = new TextEncoder(), cat = W.cat, rand = W.rand;
  let key, head, m = mode === 'rsa' ? 1 : W.isHex(secretOrPub) ? 0 : 2;
  if (m == 1) { key = rand(32); const w = new Uint8Array(await crypto.subtle.encrypt({ name: 'RSA-OAEP' }, secretOrPub, key)); head = cat(Uint8Array.of(1, w.length >> 8, w.length & 255), w); }
  else if (m == 0) { key = W.unhex(secretOrPub); head = Uint8Array.of(0); }
  else { const sa = rand(16); key = await W.kdf(secretOrPub, sa); head = cat(Uint8Array.of(2), sa); }
  const ck = await crypto.subtle.importKey('raw', key, 'AES-GCM', false, ['encrypt']);
  const parts = [cat(te.encode('ALF2'), head, Uint8Array.of(compress ? 1 : 0))]; let i = 0;
  const put = async (d, last) => { const iv = rand(12), aad = Uint8Array.of(i >>> 24, i >>> 16, i >>> 8, i, last ? 1 : 0), c = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: aad }, ck, d)), n = 12 + c.length; parts.push(Uint8Array.of(n >>> 24, n >>> 16, n >>> 8, n), iv, c); i++; };
  const nm = te.encode(name); await put(cat(Uint8Array.of(nm.length >> 8, nm.length & 255), nm), false);
  let rs = new Blob([data]).stream(); if (compress) rs = rs.pipeThrough(new CompressionStream('deflate-raw'));
  let prev = null; for await (const c of W.chunksGen(rs, 1 << 22)) { if (prev) await put(prev, false); prev = c; }
  await put(prev || new Uint8Array(0), true);
  return W.catA(parts);
};
W.chunksGen = (function () { const f = take0(/^async function\* chunks/); return vm.runInContext('(' + f.replace('async function* chunks', 'async function* ') + ')', Object.assign(ctx, { catA: W.catA })); })();
function take0(re) { const l = lines.find(x => re.test(x)); if (!l) throw new Error('no ' + re); return l; }
module.exports = W;
