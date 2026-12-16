//! File encryption.
//!
//! `ALF2` (written by this app): `"ALF2" | head | zip(1) | frames...`
//!   head: `0` (hex key) | `1, len(2 BE), RSA-OAEP(key)` | `2, salt(16)` (passphrase)
//!   frame: `len(4 BE) | iv(12) | AES-GCM(chunk)`, AAD = `index(4 BE) | last(1)`
//!   frame 0 holds `[name_len(2 BE)][name]`; the others hold the (optionally raw-deflated) data
//!   in 4 MiB pieces. `ALF1` (single envelope, read only) is still opened for old files.
//! Binary output is `.enc`; glyph output is the whole file passed through [`crate::glyph`] (`.enc.alien`).

use crate::aead::{decrypt_raw, encrypt_raw, open_b, random};
use crate::error::{CoreError, Result};
use crate::glyph;
use crate::kdf::{derive_key, hex_key, is_hex_key};
use crate::rsa_keys::{unwrap_key, wrap_key};
use flate2::write::{DeflateDecoder, DeflateEncoder};
use flate2::Compression;
use rsa::{RsaPrivateKey, RsaPublicKey};
use std::io::{Read, Write};

pub const MAGIC1: &[u8; 4] = b"ALF1";
pub const MAGIC2: &[u8; 4] = b"ALF2";
pub const CHUNK: usize = 1 << 22;
pub const ALIEN_MAX: u64 = 30_000_000;
pub const FOLDER_MAX: u64 = 500_000_000;
pub const FILE_MAX: u64 = 4_000_000_000;

pub enum EncKey<'a> {
    Secret(&'a str),
    Rsa(&'a RsaPublicKey),
}

pub enum DecKey<'a> {
    Secret(&'a str),
    Rsa(&'a RsaPrivateKey),
}

/// Buffers output and emits 4 MiB frames, holding the last one back so it can be flagged.
struct FrameWriter<'a, W: Write> {
    out: &'a mut W,
    key: [u8; 32],
    buf: Vec<u8>,
    index: u32,
}

impl<W: Write> FrameWriter<'_, W> {
    fn put(&mut self, data: &[u8], last: bool) -> Result<()> {
        let iv: [u8; 12] = random();
        let mut aad = self.index.to_be_bytes().to_vec();
        aad.push(last as u8);
        let ct = encrypt_raw(&self.key, &iv, &aad, data)?;
        let n = (12 + ct.len()) as u32;
        self.out.write_all(&n.to_be_bytes())?;
        self.out.write_all(&iv)?;
        self.out.write_all(&ct)?;
        self.index += 1;
        Ok(())
    }
    fn finish(mut self) -> Result<()> {
        let rest = std::mem::take(&mut self.buf);
        self.put(&rest, true)
    }
}

impl<W: Write> Write for FrameWriter<'_, W> {
    fn write(&mut self, data: &[u8]) -> std::io::Result<usize> {
        self.buf.extend_from_slice(data);
        while self.buf.len() > CHUNK {
            let rest = self.buf.split_off(CHUNK);
            let chunk = std::mem::replace(&mut self.buf, rest);
            self.put(&chunk, false).map_err(|e| std::io::Error::other(e.to_string()))?;
        }
        Ok(data.len())
    }
    fn flush(&mut self) -> std::io::Result<()> {
        Ok(())
    }
}

/// Encrypts `input` (stored under `name`) into `out` as ALF2 binary.
pub fn encrypt_stream<R: Read, W: Write>(name: &str, mut input: R, out: &mut W, key: EncKey, compress: bool) -> Result<()> {
    let (data_key, head): ([u8; 32], Vec<u8>) = match key {
        EncKey::Rsa(public) => {
            let k: [u8; 32] = random();
            let w = wrap_key(public, &k)?;
            let mut h = vec![1, (w.len() >> 8) as u8, w.len() as u8];
            h.extend_from_slice(&w);
            (k, h)
        }
        EncKey::Secret(s) => match hex_key(s) {
            Some(k) => (k, vec![0]),
            None => {
                let salt: [u8; 16] = random();
                let mut h = vec![2];
                h.extend_from_slice(&salt);
                (derive_key(s, &salt), h)
            }
        },
    };
    out.write_all(MAGIC2)?;
    out.write_all(&head)?;
    out.write_all(&[compress as u8])?;

    let mut fw = FrameWriter { out, key: data_key, buf: Vec::new(), index: 0 };
    let nm = name.as_bytes();
    let mut first = vec![(nm.len() >> 8) as u8, nm.len() as u8];
    first.extend_from_slice(nm);
    fw.put(&first, false)?;

    let mut tmp = vec![0u8; 1 << 16];
    if compress {
        let mut enc = DeflateEncoder::new(fw, Compression::default());
        loop {
            let n = input.read(&mut tmp)?;
            if n == 0 {
                break;
            }
            enc.write_all(&tmp[..n])?;
        }
        enc.finish()?.finish()
    } else {
        loop {
            let n = input.read(&mut tmp)?;
            if n == 0 {
                break;
            }
            fw.write_all(&tmp[..n])?;
        }
        fw.finish()
    }
}

fn read_exact_or_format<R: Read>(r: &mut R, buf: &mut [u8]) -> Result<()> {
    r.read_exact(buf).map_err(|_| CoreError::Format)
}

/// Reads 4 bytes; `Ok(None)` on clean end of stream.
fn read_len<R: Read>(r: &mut R) -> Result<Option<usize>> {
    let mut b = [0u8; 4];
    let mut got = 0;
    while got < 4 {
        let n = r.read(&mut b[got..])?;
        if n == 0 {
            return if got == 0 { Ok(None) } else { Err(CoreError::Format) };
        }
        got += n;
    }
    Ok(Some(u32::from_be_bytes(b) as usize))
}

/// Opens an ALF2 stream (after the magic). Returns the stored file name; plain data goes to
/// the writer produced by `open_out(name)`.
fn decrypt_alf2<R: Read, W: Write>(r: &mut R, key: DecKey, open_out: impl FnOnce(&str) -> std::io::Result<W>) -> Result<String> {
    let mut m = [0u8; 1];
    read_exact_or_format(r, &mut m)?;
    let data_key: [u8; 32] = match (m[0], &key) {
        (1, DecKey::Secret(_)) => return Err(CoreError::RsaMessage),
        (0 | 2, DecKey::Rsa(_)) => return Err(CoreError::AesMessage),
        (1, DecKey::Rsa(private)) => {
            let mut l = [0u8; 2];
            read_exact_or_format(r, &mut l)?;
            let mut w = vec![0u8; u16::from_be_bytes(l) as usize];
            read_exact_or_format(r, &mut w)?;
            unwrap_key(private, &w)?
        }
        (2, DecKey::Secret(s)) => {
            let mut salt = [0u8; 16];
            read_exact_or_format(r, &mut salt)?;
            derive_key(s, &salt)
        }
        (0, DecKey::Secret(s)) => hex_key(s).ok_or(CoreError::Wrong)?,
        _ => return Err(CoreError::Format),
    };
    let mut z = [0u8; 1];
    read_exact_or_format(r, &mut z)?;
    let zipped = z[0] != 0;

    let mut next = read_len(r)?;
    let mut index: u32 = 0;
    let mut name = String::from("file");
    let mut sink: Option<Sink<W>> = None;
    let mut open_out = Some(open_out);
    while let Some(n) = next {
        if n < 12 {
            return Err(CoreError::Format);
        }
        let mut d = vec![0u8; n];
        read_exact_or_format(r, &mut d)?;
        next = read_len(r)?;
        let last = next.is_none();
        let mut aad = index.to_be_bytes().to_vec();
        aad.push(last as u8);
        let pt = decrypt_raw(&data_key, &d[..12], &aad, &d[12..])?;
        if index == 0 {
            if pt.len() < 2 {
                return Err(CoreError::Format);
            }
            let l = ((pt[0] as usize) << 8) | pt[1] as usize;
            name = String::from_utf8_lossy(pt.get(2..2 + l).ok_or(CoreError::Format)?).into_owned();
            let w = (open_out.take().expect("called once"))(&safe_name(&name))?;
            sink = Some(if zipped { Sink::Inflate(DeflateDecoder::new(w)) } else { Sink::Plain(w) });
        } else if let Some(s) = sink.as_mut() {
            s.write_all(&pt).map_err(|_| CoreError::Wrong)?;
        }
        index += 1;
    }
    if index < 2 {
        return Err(CoreError::Format);
    }
    if let Some(s) = sink {
        s.finish().map_err(|_| CoreError::Wrong)?;
    }
    Ok(safe_name(&name))
}

enum Sink<W: Write> {
    Plain(W),
    Inflate(DeflateDecoder<W>),
}

impl<W: Write> Sink<W> {
    fn write_all(&mut self, d: &[u8]) -> std::io::Result<()> {
        match self {
            Sink::Plain(w) => w.write_all(d),
            Sink::Inflate(w) => w.write_all(d),
        }
    }
    fn finish(self) -> std::io::Result<()> {
        match self {
            Sink::Plain(mut w) => w.flush(),
            Sink::Inflate(w) => w.finish().and_then(|mut w| w.flush()),
        }
    }
}

/// Old single-envelope format.
fn decrypt_alf1(b: &[u8], key: DecKey) -> Result<(String, Vec<u8>)> {
    let m = *b.get(4).ok_or(CoreError::Format)?;
    match (m, &key) {
        (1, DecKey::Secret(_)) => return Err(CoreError::RsaMessage),
        (0, DecKey::Rsa(_)) => return Err(CoreError::AesMessage),
        (m, _) if m > 1 => return Err(CoreError::Format),
        _ => {}
    }
    let mut p = 5;
    let mut rsa_key = None;
    if m == 1 {
        let l = ((*b.get(5).ok_or(CoreError::Format)? as usize) << 8) | *b.get(6).ok_or(CoreError::Format)? as usize;
        if let DecKey::Rsa(private) = &key {
            rsa_key = Some(unwrap_key(private, b.get(7..7 + l).ok_or(CoreError::Format)?)?);
        }
        p = 7 + l;
    }
    let pt = open_b(b.get(p..).ok_or(CoreError::Format)?, |salt| match (&key, rsa_key) {
        (DecKey::Rsa(_), Some(k)) => Ok(k),
        (DecKey::Secret(s), _) => match salt {
            Some(sa) => Ok(derive_key(s, sa)),
            None => hex_key(s).ok_or(CoreError::Legacy),
        },
        _ => Err(CoreError::Format),
    })?;
    if pt.len() < 2 {
        return Err(CoreError::Format);
    }
    let nl = ((pt[0] as usize) << 8) | pt[1] as usize;
    let name = String::from_utf8_lossy(pt.get(2..2 + nl).ok_or(CoreError::Format)?).into_owned();
    Ok((safe_name(&name), pt[2 + nl..].to_vec()))
}

/// Strips path components and characters that are invalid in file names.
pub fn safe_name(n: &str) -> String {
    let base = n.rsplit(['/', '\\']).next().unwrap_or("");
    let s: String = base
        .chars()
        .map(|c| if matches!(c, ':' | '*' | '?' | '"' | '<' | '>' | '|') || (c as u32) < 32 { '_' } else { c })
        .collect();
    if s.is_empty() { "file".into() } else { s }
}

/// Decrypts any supported file (ALF2/ALF1, binary or glyph text). Returns the original file name.
pub fn decrypt_any<R: Read, W: Write>(mut input: R, key: DecKey, open_out: impl FnOnce(&str) -> std::io::Result<W>) -> Result<String> {
    let mut magic = [0u8; 4];
    let got = read_up_to(&mut input, &mut magic)?;
    if got == 4 && &magic == MAGIC2 {
        return decrypt_alf2(&mut input, key, open_out);
    }
    let mut all = magic[..got].to_vec();
    input.read_to_end(&mut all)?;
    if all.len() < 4 || (&all[..4] != MAGIC1 && &all[..4] != MAGIC2) {
        let text = String::from_utf8_lossy(&all);
        if glyph::contains_glyph(&text) {
            all = glyph::decode(&text);
        }
    }
    if all.len() >= 4 && &all[..4] == MAGIC2 {
        return decrypt_alf2(&mut &all[4..], key, open_out);
    }
    if all.len() < 4 || &all[..4] != MAGIC1 {
        return Err(CoreError::Format);
    }
    let (name, data) = decrypt_alf1(&all, key)?;
    let mut w = open_out(&name)?;
    w.write_all(&data)?;
    w.flush()?;
    Ok(name)
}

fn read_up_to<R: Read>(r: &mut R, buf: &mut [u8]) -> Result<usize> {
    let mut got = 0;
    while got < buf.len() {
        let n = r.read(&mut buf[got..])?;
        if n == 0 {
            break;
        }
        got += n;
    }
    Ok(got)
}

/// Heuristic from the file list: does this file name look like an encrypted output?
pub fn is_encrypted_name(name: &str) -> bool {
    name.ends_with(".enc") || name.ends_with(".alien")
}

/// Whether a secret would produce a salted (passphrase) header.
pub fn needs_kdf(secret: &str) -> bool {
    !is_hex_key(secret)
}
