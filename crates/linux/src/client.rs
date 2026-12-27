use std::collections::BTreeMap;
use std::io::Write;
use std::os::unix::net::UnixStream;
use std::path::Path;

use anyhow::{anyhow, bail, Result};

use crate::files::{self, Receiver};
use crate::wire::{self, Kind, Start};

const CACHE: &str = "SYNAPSE_CACHE";
const CACHE_DIR: &str = "/cache";

/// How the names begin that Android sets for every app, and those that only the apps may set.
const PRIVATE: [&str; 11] = [
    "ANDROID_",
    "ASEC_MOUNTPOINT",
    "BOOTCLASSPATH",
    "DEX2OATBOOTCLASSPATH",
    "DOWNLOAD_CACHE",
    "EXTERNAL_STORAGE",
    "LD_",
    "PROOT_",
    "STANDALONE_SYSTEMSERVER_JARS",
    "SYNAPSE_TOKEN",
    "SYSTEMSERVERCLASSPATH",
];

/// Has the other side run a command on the files of `work`, puts back what it left there and answers its exit code.
pub fn run(mut stream: UnixStream, start: &Start, work: &Path, out: &mut impl Write) -> Result<i32> {
    files::send(work, &mut stream)?;
    wire::write(&mut stream, Kind::Start, &serde_json::to_vec(start)?)?;

    let mut receiver = None;

    loop {
        let (kind, body) = wire::read(&mut stream)?.ok_or_else(|| anyhow!("the app closed before the command ended"))?;

        match (kind, &mut receiver) {
            (Kind::Output, None) => {
                out.write_all(&body)?;
                out.flush()?;
            }

            (Kind::Ended, None) => {
                files::clear(work)?;
                receiver = Some(Receiver::new(work));
            }

            (Kind::Entry, Some(receiver)) => receiver.entry(&body)?,
            (Kind::Data, Some(receiver)) => receiver.data(&body)?,

            (Kind::Exit, Some(receiver)) => {
                receiver.finish()?;

                return Ok(i32::from_le_bytes(body.as_slice().try_into()?));
            }

            _ => bail!("unexpected message {kind:?}"),
        }
    }
}

/// The variables of the task, without those of the app. `path` is the search path of the app.
pub fn start(args: Vec<String>, variables: impl Iterator<Item = (String, String)>, path: &str) -> Start {
    let mut variables: BTreeMap<_, _> = variables
        .filter(|(name, value)| match name.as_str() {
            "PATH" => value != path,
            "HOME" | "TMPDIR" => value != "/" && !value.starts_with("/data/"),
            _ => !PRIVATE.iter().any(|private| name.starts_with(private)),
        })
        .collect();

    let folder = variables.get(CACHE).filter(|folder| folder.starts_with('/')).cloned();

    if let Some(folder) = &folder {
        for value in variables.values_mut() {
            if let Some(rest) = value.strip_prefix(folder.as_str()) {
                *value = format!("{CACHE_DIR}{rest}");
            }
        }
    }

    Start {
        args,
        variables: variables.into_iter().collect(),
        cache: folder.map(|folder| folder.trim_matches('/').replace(|letter: char| !letter.is_ascii_alphanumeric(), "-")),
    }
}
