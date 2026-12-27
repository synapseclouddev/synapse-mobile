use std::fs::{self, DirBuilder};
use std::io::{self, Read};
use std::os::unix::fs::DirBuilderExt;
use std::os::unix::net::UnixStream;
use std::os::unix::process::ExitStatusExt;
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::thread;
use std::time::Duration;

use anyhow::{anyhow, bail, Context, Result};

use crate::files::{self, Receiver};
use crate::wire::{self, Kind, Start, CHUNK};

const POLL: Duration = Duration::from_millis(50);

static NUMBER: AtomicU64 = AtomicU64::new(0);

/// How this app starts a command.
pub struct Sandbox {
    /// A program and its first arguments, which `/bin/sh` follows. It starts in the work folder.
    pub program: Vec<String>,
    pub variables: Vec<(String, String)>,
    pub works: PathBuf,
    pub caches: PathBuf,
}

struct Work(PathBuf);

impl Work {
    fn new(parent: &Path) -> Result<Self> {
        let path = parent.join(NUMBER.fetch_add(1, Ordering::Relaxed).to_string());

        DirBuilder::new().mode(0o700).create(&path).with_context(|| path.display().to_string())?;

        Ok(Self(path))
    }
}

impl Drop for Work {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

/// Runs one command for the client at the other end. The command dies when the client does.
pub fn serve(mut stream: UnixStream, sandbox: &Sandbox) -> Result<()> {
    let work = Work::new(&sandbox.works)?;
    let start = receive(&mut stream, &work.0)?;
    let code = run(&stream, sandbox, &start, &work.0)?;

    wire::write(&mut stream, Kind::Ended, &[])?;
    files::send(&work.0, &mut stream)?;

    wire::write(&mut stream, Kind::Exit, &code.to_le_bytes())
}

fn receive(stream: &mut UnixStream, work: &Path) -> Result<Start> {
    let mut receiver = Receiver::new(work);

    loop {
        let (kind, body) = wire::read(stream)?.ok_or_else(|| anyhow!("the client left"))?;

        match kind {
            Kind::Entry => receiver.entry(&body)?,
            Kind::Data => receiver.data(&body)?,

            Kind::Start => {
                receiver.finish()?;

                return Ok(serde_json::from_slice(&body)?);
            }

            _ => bail!("unexpected message {kind:?}"),
        }
    }
}

fn command(sandbox: &Sandbox, start: &Start, work: &Path) -> Result<Command> {
    let [program, first @ ..] = sandbox.program.as_slice() else {
        bail!("no program runs the commands");
    };

    let mut command = Command::new(program);
    command.args(first);

    if let Some(name) = &start.cache {
        if name.is_empty() || !name.chars().all(|letter| letter.is_ascii_alphanumeric() || letter == '-') {
            bail!("unsafe cache name {name:?}");
        }

        let folder = sandbox.caches.join(name);

        fs::create_dir_all(&folder)?;
        command.arg("-b").arg(format!("{}:/cache", folder.display()));
    }

    command
        .arg("/bin/sh")
        .args(&start.args)
        .env_clear()
        .envs(sandbox.variables.iter().cloned())
        .envs(start.variables.iter().filter(|(name, _)| !name.starts_with("PROOT_")).cloned())
        .current_dir(work)
        .stdin(Stdio::null());

    Ok(command)
}

fn run(stream: &UnixStream, sandbox: &Sandbox, start: &Start, work: &Path) -> Result<i32> {
    let (mut printed, writer) = io::pipe()?;
    let mut command = command(sandbox, start, work)?;
    command.stdout(writer.try_clone()?).stderr(writer);

    let mut child = command.spawn().context("the command did not start")?;
    drop(command);

    let mut out = stream.try_clone()?;

    let output = thread::spawn(move || {
        let mut buffer = vec![0; CHUNK];

        while let Ok(count @ 1..) = printed.read(&mut buffer) {
            if wire::write(&mut out, Kind::Output, &buffer[..count]).is_err() {
                break;
            }
        }
    });

    let gone = Arc::new(AtomicBool::new(false));
    let left = gone.clone();
    let mut input = stream.try_clone()?;

    thread::spawn(move || {
        let _ = input.read(&mut [0]);
        left.store(true, Ordering::Relaxed);
    });

    let status = loop {
        if let Some(status) = child.try_wait()? {
            break status;
        }

        if gone.load(Ordering::Relaxed) {
            child.kill()?;
            child.wait()?;

            bail!("the client left");
        }

        thread::sleep(POLL);
    };

    output.join().map_err(|_| anyhow!("the output was lost"))?;

    Ok(status.code().unwrap_or_else(|| 128 + status.signal().unwrap_or_default()))
}
