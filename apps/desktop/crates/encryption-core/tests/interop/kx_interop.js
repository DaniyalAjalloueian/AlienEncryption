// node kx_interop.js /path/to/index.html /path/to/interop_peer
// (build the peer with: cargo build --release -p encryption-core --example interop_peer)
// Runs the web app's own key-exchange steps (xStart/xRespond/xFinish) against the Rust
// implementation in both directions, for the hybrid and the classic protocol.
const W = require('./web_reference.js');
const { spawn } = require('child_process');
const peer = spawn(process.argv[3], [], { stdio: ['pipe', 'pipe', 'inherit'] });
let buf = '', waiters = [];
peer.stdout.on('data', d => { buf += d; let i; while ((i = buf.indexOf('\n')) >= 0) { waiters.shift()(buf.slice(0, i)); buf = buf.slice(i + 1); } });
const ask = c => new Promise(r => { waiters.push(r); peer.stdin.write(c + '\n'); });
const te = new TextEncoder(), cat = W.cat, hex = W.hex, EC = { name: 'ECDH', namedCurve: 'P-256' }, NONE = new Uint8Array(0);
// RFC 5869 HKDF-SHA256 (single output block) via HMAC: Node's WebCrypto rejects `info` > 1024 bytes,
// browsers do not, and the hybrid transcript is ~2.4 KB.
const nodeCrypto = require('crypto');
const kxKdf = async (parts, info) => {
  const prk = nodeCrypto.createHmac('sha256', Buffer.alloc(32)).update(Buffer.from(cat(...parts))).digest();
  return new Uint8Array(nodeCrypto.createHmac('sha256', prk).update(Buffer.from(info)).update(Buffer.from([1])).digest());
};
const ecdh = async (priv, raw) => new Uint8Array(await crypto.subtle.deriveBits({ name: 'ECDH', public: await crypto.subtle.importKey('raw', raw, EC, false, []) }, priv, 256));
const done = async (parts, tr) => ({ key: hex(await kxKdf(parts, cat(te.encode('alien-key'), tr))), chk: hex((await kxKdf(parts, cat(te.encode('alien-chk'), tr))).slice(0, 6)).match(/.{4}/g).join(' ').toUpperCase() });
let ok = true;
const check = (n, c) => { console.log((c ? 'PASS ' : 'FAIL ') + n); ok = ok && c; };
(async () => {
  for (const h of [true, false]) {
    const tag = h ? 'hybrid' : 'classic';
    // web initiates (xStart) -> Rust responds -> web finishes (xFinish)
    const kp = await crypto.subtle.generateKey(EC, false, ['deriveBits']);
    const kem = h ? W.MLKEM.keygen() : null;
    const o = cat(Uint8Array.of(h ? 0xA2 : 0xA1), new Uint8Array(await crypto.subtle.exportKey('raw', kp.publicKey)), h ? kem.publicKey : NONE);
    const [rb, rkey, rchk1, rchk2, rchk3] = (await ask('respond ' + W.b64(o))).split(' ');
    const r = W.unb64(rb);
    const ec = await ecdh(kp.privateKey, r.slice(1, 66));
    const ss = h ? W.MLKEM.decapsulate(r.slice(66), kem.secretKey) : NONE;
    const web = await done([ec, ss], cat(o, r));
    check(`${tag}: web initiator, Rust responder -> same key`, web.key === rkey);
    check(`${tag}: web initiator, Rust responder -> same check code`, web.chk === [rchk1, rchk2, rchk3].join(' '));

    // Rust initiates -> web responds (xRespond) -> Rust finishes
    const ro = W.unb64(await ask('start ' + (h ? 'h' : 'c')));
    const kp2 = await crypto.subtle.generateKey(EC, false, ['deriveBits']);
    const my = new Uint8Array(await crypto.subtle.exportKey('raw', kp2.publicKey));
    const ec2 = await ecdh(kp2.privateKey, ro.slice(1, 66));
    let ss2 = NONE, ct = NONE;
    if (h) { const x = W.MLKEM.encapsulate(ro.slice(66)); ct = x.cipherText; ss2 = x.sharedSecret; }
    const rp = cat(Uint8Array.of(h ? 0xB2 : 0xB1), my, ct);
    const web2 = await done([ec2, ss2], cat(ro, rp));
    const [fkey, c1, c2, c3] = (await ask('finish ' + W.b64(rp))).split(' ');
    check(`${tag}: Rust initiator, web responder -> same key`, web2.key === fkey);
    check(`${tag}: Rust initiator, web responder -> same check code`, web2.chk === [c1, c2, c3].join(' '));
  }
  peer.stdin.end();
  process.exit(ok ? 0 : 1);
})();
