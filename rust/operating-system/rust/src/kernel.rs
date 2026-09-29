//! The kernel: all state, and the handlers behind each export.
//!
//! Everything here runs to completion quickly and returns. Waiting happens
//! in the host between calls: `on_tick` returns the next time the kernel
//! wants to run, and host events (input, frames, child output, socket
//! requests) call in earlier.

use crate::console::{Console, Term};
use crate::gfx::Plane;
use crate::gfx_test::GfxTest;
use crate::jobs::{JobEvent, Jobs};
use crate::lineedit::{Key, LineEditor};
use crate::net::ipc::{IpcEffects, SocketIpc, IPC_PENDING};
use crate::net::{self, min_opt, Net};
use crate::sessions::{Services, Sessions};
use crate::shell::{Outcome, Shell, SwitchCmd};
use crate::switch_svc::{CliState, SwitchService};

// Remote shell session syscalls (sshd), carried over handle_sock_ipc.
// Must match WasiFunctions.java (SocketFd.SESSION_*).
const SESSION_SPAWN: i32 = 20;
const SESSION_WRITE: i32 = 21;
const SESSION_READ: i32 = 22;
const SESSION_READ_BLOCKING: i32 = 23;
const SESSION_STATUS: i32 = 24;
const SESSION_CLOSE: i32 = 25;
const SESSION_RESIZE: i32 = 26;

pub const IRQ_KEYBOARD: i32 = 1;
pub const IRQ_REDSTONE: i32 = 2;
pub const IRQ_NETWORK: i32 = 3;
pub const IRQ_MOUSE: i32 = 4;
pub const IRQ_TERMINATE: i32 = 15;

/// While a program runs, poll its output at least this often even if the
/// host misses a wake-up.
const JOB_POLL_MS: i64 = 50;

#[derive(Clone, Copy, PartialEq, Eq)]
enum Ui {
    /// Shell prompt is showing; input goes to the line editor.
    Prompt,
    /// A foreground program owns the keyboard.
    Program,
    /// The switch CLI is open.
    SwitchCli,
    /// `gfxtest` is running.
    Gfx,
}

pub struct Kernel {
    con: Console,
    editor: LineEditor,
    shell: Shell,
    jobs: Jobs,
    net: Net,
    ipc: SocketIpc,
    switch: SwitchService,
    gfx: Option<(GfxTest, i64)>,
    ui: Ui,
    sessions: Sessions,
    /// pid -> (started_ms, timeout_ms) of a pending SESSION_READ_BLOCKING.
    session_waits: std::collections::BTreeMap<i32, (i64, i64)>,
}

impl Kernel {
    pub fn boot(now: i64) -> Kernel {
        let mut con = Console::new();
        con.clear();
        let mut net = Net::new(now);
        if net::config::load(&mut net.stack, now) {
            // Interfaces saved as `down` are physically disabled too.
            for i in 0..net.port_count() {
                if net.stack.iface(i).is_some_and(|f| !f.admin_up) {
                    crate::hal::net::set_admin_state(i, false);
                }
            }
            con.println("Network config restored.");
        }
        con.println("================================================================================");
        con.println("                         TERMINAL OS v2.0                                       ");
        con.println("================================================================================");
        con.println("");
        con.println("Welcome to Terminal OS!");
        con.println("Type 'help' for a list of available commands.");
        con.println("");
        let mut k = Kernel {
            con,
            editor: LineEditor::new(),
            shell: Shell::new(),
            jobs: Jobs::new(),
            net,
            ipc: SocketIpc::new(),
            switch: SwitchService::new(),
            gfx: None,
            ui: Ui::Prompt,
            sessions: Sessions::new(),
            session_waits: std::collections::BTreeMap::new(),
        };
        k.prompt();
        k
    }

    pub fn snapshot_state(&mut self) -> bool {
        self.pump_jobs(crate::hal::now_ms());
        let manifest = serde_json::json!({"version": 1, "cwd": self.shell.cwd,
            "environment": self.shell.environment, "jobs": self.jobs.resume_jobs()});
        serde_json::to_vec(&manifest).ok().is_some_and(|bytes| crate::fs::write(".ecm/runtime.json", &bytes))
    }

    pub fn restore_state(&mut self) -> bool {
        #[derive(serde::Deserialize)]
        struct Manifest { version: u32, cwd: String, environment: std::collections::BTreeMap<String, String>, jobs: Vec<crate::jobs::ResumeJob> }
        let Some(bytes) = crate::hal::file::read(".ecm/runtime.json") else { return false };
        let Ok(manifest) = serde_json::from_slice::<Manifest>(&bytes) else { return false };
        if manifest.version != 1 || manifest.jobs.len() > 64 || self.jobs.any_running() { return false; }
        for job in manifest.jobs {
            self.shell.cwd = job.cwd;
            self.shell.environment = job.environment;
            let command = job.command.trim();
            let command = if crate::parse::parse_pipeline(command).background { command.strip_suffix('&').unwrap_or(command).trim_end() } else { command };
            let command = if job.background { format!("{} &", command) } else { command.to_string() };
            let before = self.jobs.resume_jobs().len();
            self.run_line(&command, crate::hal::now_ms());
            if self.jobs.resume_jobs().len() != before + 1 { self.jobs.kill_all(); return false; }
        }
        self.shell.cwd = manifest.cwd;
        self.shell.environment = manifest.environment;
        true
    }

    fn prompt(&mut self) {
        for n in self.jobs.take_notices() {
            self.con.println(&n);
        }
        let p = match self.ui {
            Ui::SwitchCli => self.switch.prompt(),
            _ => self.shell.prompt(),
        };
        self.con.print(&p);
    }

    // ------------------------------------------------------------ input

    pub fn on_input(&mut self, bytes: &[u8], now: i64) {
        let mut i = 0;
        while i < bytes.len() {
            match self.ui {
                Ui::Program => {
                    // Everything up to a Ctrl+T goes to the program's stdin.
                    let end = bytes[i..].iter().position(|&b| b == 0x14).map(|p| i + p).unwrap_or(bytes.len());
                    if end > i {
                        self.jobs.send_input(&bytes[i..end]);
                    }
                    if end < bytes.len() {
                        self.terminate(now);
                        i = end + 1;
                    } else {
                        i = end;
                    }
                }
                Ui::Gfx => {
                    if bytes[i] == 0x14 {
                        self.terminate(now);
                    }
                    i += 1;
                }
                Ui::Prompt | Ui::SwitchCli => {
                    let b = bytes[i];
                    i += 1;
                    match self.editor.feed(b, &mut self.con) {
                        Some(Key::Line(line)) => self.run_line(&line, now),
                        Some(Key::Terminate) => self.terminate(now),
                        None => {}
                    }
                }
            }
        }
    }

    fn run_line(&mut self, line: &str, now: i64) {
        if self.ui == Ui::SwitchCli {
            match self.switch.exec(line, &mut self.net, &mut self.con, now) {
                CliState::Open => {}
                CliState::Closed => self.ui = Ui::Prompt,
            }
            self.prompt();
            return;
        }
        match self.shell.execute(line, &mut self.con) {
            Outcome::Done => {}
            Outcome::Foreground(pids, _) => {
                self.jobs.start_foreground(pids, line.to_string());
                self.jobs.configure_latest(&self.shell.cwd, &self.shell.environment);
                self.ui = Ui::Program;
                return; // prompt when the job ends
            }
            Outcome::Background(pids, _) => {
                let first = pids[0];
                let id = self.jobs.start_background(pids, line.to_string());
                self.jobs.configure_latest(&self.shell.cwd, &self.shell.environment);
                self.con.println(&format!("[{}] {}", id, first));
            }
            Outcome::Resume(spec) => {
                if self.jobs.foreground(&spec) {
                    self.ui = Ui::Program;
                    return;
                }
                self.con.println("fg: no such job");
            }
            Outcome::ListJobs => self.jobs.list(&mut self.con),
            Outcome::Exit => self.con.println("Use Ctrl+T to stop a program; the shell always stays running."),
            Outcome::Switch(cmd) => match cmd {
                SwitchCmd::EnterCli => {
                    if self.switch.enter_cli(&mut self.net, &mut self.con, now) {
                        self.ui = Ui::SwitchCli;
                    }
                }
                SwitchCmd::StartDetached => self.switch.start_detached(&mut self.net, &mut self.con, now),
                SwitchCmd::Stop => self.switch.stop_cmd(&mut self.net, &mut self.con),
            },
            Outcome::GfxTest(args) => {
                if let Some((job, at)) = GfxTest::start(&args, &mut self.con, now) {
                    self.gfx = Some((job, at));
                    self.ui = Ui::Gfx;
                    return;
                }
            }
        }
        self.prompt();
    }

    /// Ctrl+T: stop whatever owns the terminal and return to the prompt.
    /// Background jobs and a background switch keep running.
    fn terminate(&mut self, now: i64) {
        match self.ui {
            Ui::Program => {
                self.jobs.kill_foreground();
                // Collect the exit so its IPC session is released promptly.
                self.pump_jobs(now);
            }
            Ui::Gfx => {
                if let Some((mut job, _)) = self.gfx.take() {
                    job.abort();
                }
            }
            Ui::SwitchCli => self.switch.leave_cli(&mut self.net, &mut self.con),
            Ui::Prompt => {}
        }
        Plane::Terminal.reset();
        self.editor.clear();
        self.ui = Ui::Prompt;
        self.con.println("");
        self.con.println("^T - Program terminated");
        self.prompt();
    }

    // ------------------------------------------------------------ events

    pub fn on_interrupt(&mut self, irq: i32, _payload: &[u8], now: i64) {
        match irq {
            IRQ_NETWORK => {
                self.net.rx(now);
                self.show_console_log();
            }
            IRQ_TERMINATE => self.terminate(now),
            // Keyboard/redstone/mouse IRQs are for WASI programs, which read
            // them through their own host functions.
            _ => {}
        }
    }

    /// A child exited: release its sockets, and if it was an sshd, close
    /// the shell sessions it owned (and their programs).
    fn child_exited(&mut self, pid: i32) {
        self.ipc.destroy_session(&mut self.net.stack, pid);
        self.session_waits.remove(&pid);
        for killed in self.sessions.close_owned_by(pid) {
            self.ipc.destroy_session(&mut self.net.stack, killed);
        }
    }

    fn pump_jobs(&mut self, _now: i64) {
        for pid in self.sessions.pump() {
            self.child_exited(pid);
        }
        for ev in self.jobs.pump(&mut self.con) {
            match ev {
                JobEvent::Exited(pid) => self.child_exited(pid),
                JobEvent::ForegroundDone(status) => {
                    if self.ui == Ui::Program {
                        if status != 0 {
                            self.con.println(&format!("Process exited with code {}", status));
                        }
                        self.con.println("");
                        self.ui = Ui::Prompt;
                        self.prompt();
                    }
                }
            }
        }
    }

    /// Show switch log events (`logging console`) without losing what the
    /// user is typing: print them on their own lines, then redraw the prompt.
    fn show_console_log(&mut self) {
        let lines = self.net.take_console_log();
        if lines.is_empty() {
            return;
        }
        let at_prompt = matches!(self.ui, Ui::Prompt | Ui::SwitchCli);
        self.con.print("\r\x1b[K");
        for l in &lines {
            self.con.println(l);
        }
        if at_prompt {
            self.prompt();
            let pending = self.editor.pending().to_string();
            self.con.print(&pending);
        }
    }

    /// Timers, child output, gfx frames. Returns the next absolute deadline
    /// in ms, or -1 if the kernel has nothing scheduled.
    pub fn on_tick(&mut self, now: i64) -> i64 {
        self.pump_jobs(now);
        let mut deadline = self.net.poll(now);
        self.show_console_log();
        if let Some((job, at)) = self.gfx.as_mut() {
            if now >= *at {
                match job.step(&mut self.con, now) {
                    Some(next) => *at = next,
                    None => {
                        self.gfx = None;
                        if self.ui == Ui::Gfx {
                            self.ui = Ui::Prompt;
                            self.prompt();
                        }
                    }
                }
            }
            if let Some((_, at)) = self.gfx.as_ref() {
                deadline = min_opt(deadline, Some(*at));
            }
        }
        if self.jobs.any_running() || self.sessions.any_jobs() {
            deadline = min_opt(deadline, Some(now + JOB_POLL_MS));
        }
        deadline = min_opt(deadline, self.ipc.next_deadline());
        for &(start, timeout) in self.session_waits.values() {
            deadline = min_opt(deadline, Some(start + timeout));
        }
        deadline.map(|d| d.max(now)).unwrap_or(-1)
    }

    pub fn sock_ipc(&mut self, pid: i32, syscall: i32, args: &[u8], result: &mut [u8], now: i64) -> i32 {
        if (SESSION_SPAWN..=SESSION_RESIZE).contains(&syscall) {
            let r = self.session_ipc(pid, syscall, args, result, now);
            self.net.flush(now);
            return r;
        }
        let mut fx = IpcEffects::default();
        let r = self.ipc.dispatch(&mut self.net.stack, pid, syscall, args, result, now, &mut fx);
        for (idx, up) in fx.admin {
            if idx < self.net.port_count() {
                crate::hal::net::set_admin_state(idx, up);
            }
        }
        if fx.config_changed {
            net::config::save(&self.net.stack);
        }
        // Socket calls queue frames; send them now rather than next tick.
        self.net.flush(now);
        if r == IPC_PENDING {
            IPC_PENDING
        } else {
            r
        }
    }

    /// Remote shell session syscalls from sshd. Result encoding matches the
    /// socket syscalls: `[status i32][payload]`, or IPC_PENDING.
    fn session_ipc(&mut self, pid: i32, syscall: i32, args: &[u8], result: &mut [u8], now: i64) -> i32 {
        fn i32_at(a: &[u8], off: usize) -> Option<i32> {
            a.get(off..off + 4).map(|b| i32::from_le_bytes([b[0], b[1], b[2], b[3]]))
        }
        fn blob(a: &[u8], off: usize) -> Option<&[u8]> {
            let n = a.get(off..off + 2).map(|b| u16::from_le_bytes([b[0], b[1]]) as usize)?;
            a.get(off + 2..off + 2 + n)
        }
        let out = |result: &mut [u8], status: i32, payload: &[u8]| -> i32 {
            if result.len() < 4 {
                return -1;
            }
            result[..4].copy_from_slice(&status.to_le_bytes());
            let n = payload.len().min(result.len() - 4);
            result[4..4 + n].copy_from_slice(&payload[..n]);
            (4 + n) as i32
        };
        if syscall == SESSION_SPAWN {
            let user = blob(args, 0).and_then(|b| core::str::from_utf8(b).ok()).unwrap_or("");
            return match self.sessions.spawn(pid, user) {
                Some(id) => out(result, id, &[]),
                None => out(result, -1, &[]),
            };
        }
        let Some(id) = i32_at(args, 0) else { return out(result, -1, &[]) };
        // Only the sshd that created a session may drive it.
        let Some(owner) = self.sessions.get(id).map(|s| s.owner) else {
            return out(result, -1, &[]);
        };
        if owner != pid {
            return out(result, -1, &[]);
        }
        match syscall {
            SESSION_WRITE => {
                let Some(data) = blob(args, 4) else { return out(result, -1, &[]) };
                let data = data.to_vec();
                let mut svc = Services { net: &mut self.net, switch: &mut self.switch };
                self.sessions.input(id, &data, &mut svc, now);
                // The line may have started programs or produced output.
                self.pump_jobs(now);
                out(result, data.len() as i32, &[])
            }
            SESSION_READ | SESSION_READ_BLOCKING => {
                let max = i32_at(args, 4).unwrap_or(0).clamp(0, (result.len().saturating_sub(4)) as i32) as usize;
                self.pump_jobs(now);
                if self.sessions.has_output(id) {
                    self.session_waits.remove(&pid);
                    let data = self.sessions.read(id, max).unwrap_or_default();
                    return out(result, data.len() as i32, &data);
                }
                if self.sessions.get(id).is_some_and(|s| s.exited) {
                    self.session_waits.remove(&pid);
                    return out(result, if syscall == SESSION_READ { 0 } else { -1 }, &[]);
                }
                if syscall == SESSION_READ {
                    return out(result, 0, &[]);
                }
                let timeout = i32_at(args, 8).unwrap_or(0).max(0) as i64;
                let (start, _) = *self.session_waits.entry(pid).or_insert((now, timeout));
                if now - start >= timeout {
                    self.session_waits.remove(&pid);
                    return out(result, 0, &[]);
                }
                IPC_PENDING
            }
            SESSION_STATUS => {
                let exited = self.sessions.get(id).is_some_and(|s| s.exited);
                out(result, exited as i32, &[])
            }
            SESSION_CLOSE => {
                for killed in self.sessions.close(id) {
                    self.ipc.destroy_session(&mut self.net.stack, killed);
                }
                out(result, 0, &[])
            }
            SESSION_RESIZE => {
                let w = i32_at(args, 4).unwrap_or(80).clamp(0, 1000) as u16;
                let h = i32_at(args, 8).unwrap_or(24).clamp(0, 1000) as u16;
                self.sessions.resize(id, w, h);
                out(result, 0, &[])
            }
            _ => out(result, -1, &[]),
        }
    }

    /// After a host-forced trap unwound an export mid-operation: return to a
    /// clean prompt. Jobs, sockets and the switch are left as they are.
    pub fn recover(&mut self, now: i64) {
        if let Some((mut job, _)) = self.gfx.take() {
            job.abort();
        }
        if self.ui == Ui::Program {
            self.jobs.kill_foreground();
            self.pump_jobs(now);
        }
        if self.ui == Ui::SwitchCli {
            self.switch.leave_cli(&mut self.net, &mut self.con);
        }
        self.editor.clear();
        self.ui = Ui::Prompt;
        self.con.println("");
        self.con.println("^T - Program terminated");
        self.prompt();
    }
}

#[cfg(test)]
mod portable_tests {
    use super::*;
    use crate::hal::ffi;
    #[test]
    fn manifest_preserves_quoted_pipeline_jobs_and_launch_context() {
        let _lock = crate::hal::test_lock();
        ffi::FILES.with(|f| { let mut f = f.borrow_mut(); f.clear(); f.insert("server-bin/echo.wasm".into(), vec![0]); f.insert("server-bin/uppercase.wasm".into(), vec![0]); });
        ffi::SPAWNED.with(|s| s.borrow_mut().clear());
        ffi::RUNNING.with(|v| *v.borrow_mut() = true);
        let mut kernel = Kernel::boot(0);
        kernel.shell.cwd = "scripts".into(); kernel.shell.environment.insert("MODE".into(), "drive carefully".into());
        kernel.run_line("echo 'service one' &", 0);
        kernel.run_line("echo 'service two' &", 0);
        let command = "echo 'hello world' | uppercase > result.txt 2>&1";
        kernel.run_line(command, 0);
        assert!(kernel.snapshot_state());
        let bytes = crate::hal::file::read(".ecm/runtime.json").unwrap();
        let manifest: serde_json::Value = serde_json::from_slice(&bytes).unwrap();
        assert_eq!(manifest["jobs"].as_array().unwrap().len(), 3);
        assert_eq!(manifest["jobs"][2]["command"], command);
        assert_eq!(manifest["jobs"][2]["cwd"], "scripts");
        assert_eq!(manifest["jobs"][2]["environment"]["MODE"], "drive carefully");
        let mut restored = Kernel::boot(0);
        assert!(restored.restore_state()); assert!(restored.jobs.has_foreground());
        assert_eq!(restored.jobs.resume_jobs().len(), 3);
        assert!(!restored.restore_state()); // Cannot duplicate a running instance.
        ffi::RUNNING.with(|v| *v.borrow_mut() = false);
    }
    #[test]
    fn completed_jobs_are_removed_and_empty_manifest_does_not_launch() {
        let _lock = crate::hal::test_lock();
        ffi::RUNNING.with(|v| *v.borrow_mut() = false);
        ffi::FILES.with(|f| { let mut f = f.borrow_mut(); f.clear(); f.insert("server-bin/echo.wasm".into(), vec![0]); });
        let mut kernel = Kernel::boot(0); kernel.run_line("echo done", 0);
        assert!(kernel.snapshot_state()); assert!(kernel.jobs.resume_jobs().is_empty());
        ffi::SPAWNED.with(|s| s.borrow_mut().clear());
        let mut restored = Kernel::boot(0); assert!(restored.restore_state());
        ffi::SPAWNED.with(|s| assert!(s.borrow().is_empty()));
        crate::fs::write(".ecm/runtime.json", b"{\"version\":9,\"cwd\":\"\",\"environment\":{},\"jobs\":[]}");
        assert!(!restored.restore_state());
    }
}
