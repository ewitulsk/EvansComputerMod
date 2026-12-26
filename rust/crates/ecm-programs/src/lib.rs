//! Programs started by a program: `shell.start`, `running`, `output`, `send`,
//! `stop` and `run` in Python and Lua, over the kernel's command sessions
//! ([`ecm_host_abi::ipc::spawn_command`]).
//!
//! A session keeps its output until its owner reads it, and a session with a
//! full buffer stalls its program, so everything here that looks at a program
//! also collects what it printed.

use std::cell::RefCell;
use std::collections::BTreeMap;
use std::time::{Duration, Instant};

use ecm_host_abi::ipc;

/// Output kept per program while nobody reads it; the oldest is dropped.
const KEEP: usize = 256 * 1024;

thread_local! {
    /// What each started program printed and nobody has read yet.
    static OUTPUT: RefCell<BTreeMap<i32, Vec<u8>>> = const { RefCell::new(BTreeMap::new()) };
}

/// Start one shell command line without waiting for it. Returns its id.
pub fn start(command: &str) -> Result<i32, String> {
    if command.trim().is_empty() {
        return Err("no command".into());
    }
    let mut id = ipc::spawn_command("program", command);
    if id < 0 {
        // Every session is taken: let go of our programs that have ended.
        let ours: Vec<i32> = OUTPUT.with(|o| o.borrow().keys().copied().collect());
        for old in ours {
            if ipc::session_status(old) != 0 {
                stop(old);
            }
        }
        id = ipc::spawn_command("program", command);
    }
    if id < 0 {
        return Err("too many programs are running".into());
    }
    OUTPUT.with(|o| o.borrow_mut().insert(id, Vec::new()));
    Ok(id)
}

/// Is the program still running? False for one that was stopped or never started.
pub fn running(id: i32) -> bool {
    let running = known(id) && ipc::session_status(id) == 0;
    collect(id);
    running
}

/// What the program printed since the last call.
pub fn output(id: i32) -> String {
    let ended = !running(id);
    OUTPUT.with(|o| o.borrow_mut().get_mut(&id).map(|b| take_text(b, ended)).unwrap_or_default())
}

/// Type text at the program (end a line with "\n"). False when it isn't running.
pub fn send(id: i32, text: &[u8]) -> bool {
    running(id) && ipc::session_write(id, text) >= 0
}

/// Kill the program if it still runs, and forget it. False when there is no such program.
pub fn stop(id: i32) -> bool {
    let known = OUTPUT.with(|o| o.borrow_mut().remove(&id)).is_some();
    if known {
        ipc::session_close(id);
    }
    known
}

/// Run a command line to its end and return what it printed. With a timeout,
/// a program that takes longer is killed and that is the error.
pub fn run(command: &str, timeout: Option<f64>) -> Result<String, String> {
    let id = start(command)?;
    let limit = timeout.filter(|t| t.is_finite()).map(|t| Duration::from_secs_f64(t.clamp(0.0, 1e9)));
    let began = Instant::now();
    while running(id) {
        if limit.is_some_and(|l| began.elapsed() >= l) {
            stop(id);
            return Err(format!("{command}: still running after {} s, stopped", timeout.unwrap_or(0.0)));
        }
        std::thread::sleep(Duration::from_millis(20));
    }
    let text = output(id);
    stop(id);
    Ok(text)
}

fn known(id: i32) -> bool {
    OUTPUT.with(|o| o.borrow().contains_key(&id))
}

fn collect(id: i32) {
    if !known(id) {
        return;
    }
    let mut buf = [0u8; 4096];
    loop {
        let n = ipc::session_read(id, &mut buf);
        if n <= 0 {
            return;
        }
        OUTPUT.with(|o| {
            if let Some(b) = o.borrow_mut().get_mut(&id) {
                b.extend_from_slice(&buf[..n as usize]);
                if b.len() > KEEP {
                    b.drain(..b.len() - KEEP);
                }
            }
        });
    }
}

/// Take the text out of `buf`, with a terminal's CRLF as "\n". While the
/// program runs, a character or CRLF cut in half at the end stays for later.
fn take_text(buf: &mut Vec<u8>, ended: bool) -> String {
    let mut end = buf.len();
    if !ended {
        if let Err(e) = std::str::from_utf8(buf) {
            if e.error_len().is_none() {
                end = e.valid_up_to();
            }
        }
        // A lone cut character at the very end, after invalid bytes further up.
        let tail = end.saturating_sub(3);
        for i in tail..end {
            if buf[i] >= 0xC0 && std::str::from_utf8(&buf[i..end]).is_err_and(|e| e.error_len().is_none()) {
                end = i;
                break;
            }
        }
        if end > 0 && buf[end - 1] == b'\r' {
            end -= 1;
        }
    }
    let taken: Vec<u8> = buf.drain(..end).collect();
    String::from_utf8_lossy(&taken).replace("\r\n", "\n")
}

#[cfg(test)]
mod tests {
    use super::take_text;

    #[test]
    fn text_has_plain_newlines_and_whole_characters() {
        let mut b = b"one\r\ntwo\r".to_vec();
        assert_eq!(take_text(&mut b, false), "one\ntwo");
        b.extend_from_slice("\n\u{e9}".as_bytes());
        let last = b.pop().unwrap(); // half of the e-acute
        assert_eq!(take_text(&mut b, false), "\n");
        b.push(last);
        assert_eq!(take_text(&mut b, false), "\u{e9}");
        assert!(b.is_empty());
    }

    #[test]
    fn an_ended_program_keeps_nothing_back() {
        let mut b = b"bar\r".to_vec();
        assert_eq!(take_text(&mut b, true), "bar\r");
        let mut cut = vec![b'x', 0xC3];
        assert_eq!(take_text(&mut cut, true), "x\u{fffd}");
        assert!(cut.is_empty());
        // Invalid bytes don't hold later text back.
        let mut bad = vec![0xFF, b'a', 0xE2, 0x82];
        assert_eq!(take_text(&mut bad, false), "\u{fffd}a");
        assert_eq!(bad, [0xE2, 0x82]);
    }
}
