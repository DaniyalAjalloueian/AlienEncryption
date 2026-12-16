//! Line-protocol peer used by tests/interop/kx_interop.js to check key-exchange compatibility
//! with the web app.   start <h|c> | respond <offer_b64> | finish <reply_b64>
use encryption_core::codec::{b64, unb64};
use encryption_core::kx::{self, Protocol};
use std::io::{BufRead, Write};

fn main() {
    let mut pending = None;
    let stdin = std::io::stdin();
    let mut out = std::io::stdout();
    for line in stdin.lock().lines() {
        let line = line.unwrap();
        let mut it = line.split_whitespace();
        let reply = match (it.next(), it.next()) {
            (Some("start"), Some(p)) => {
                let o = kx::start(if p == "h" { Protocol::Hybrid } else { Protocol::Classic });
                let s = b64(&o.bytes);
                pending = Some(o);
                s
            }
            (Some("respond"), Some(o)) => match kx::respond(&unb64(o).unwrap()) {
                Ok((r, s)) => format!("{} {} {}", b64(&r), hex::encode(s.key), s.check_code()),
                Err(e) => format!("ERR {e}"),
            },
            (Some("finish"), Some(r)) => match kx::finish(pending.as_ref().unwrap(), &unb64(r).unwrap()) {
                Ok(s) => format!("{} {}", hex::encode(s.key), s.check_code()),
                Err(e) => format!("ERR {e}"),
            },
            _ => "ERR bad command".into(),
        };
        writeln!(out, "{reply}").unwrap();
        out.flush().unwrap();
    }
}
