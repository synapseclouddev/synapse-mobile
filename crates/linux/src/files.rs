use std::fs::{self, DirBuilder, File, OpenOptions};
use std::io::{Read, Write};
use std::os::unix::fs::{symlink, DirBuilderExt, OpenOptionsExt, PermissionsExt};
use std::path::{Component, Path, PathBuf};

use anyhow::{bail, Context, Result};
use serde::{Deserialize, Serialize};

use crate::wire::{self, Kind, CHUNK};

/// proot keeps a hard link as a link to a file with this prefix.
const HARD_LINK: &str = ".l2s.";

#[derive(Serialize, Deserialize)]
enum Content {
    Folder,
    File { size: u64 },
    Link { target: String },
}

#[derive(Serialize, Deserialize)]
struct Entry {
    path: String,
    mode: u32,
    content: Content,
}

/// Sends what is in `root`. A link that leads outside it is left out.
pub fn send(root: &Path, out: &mut impl Write) -> Result<()> {
    let root = root.canonicalize()?;

    folder(&root, &root, out)
}

fn folder(root: &Path, dir: &Path, out: &mut impl Write) -> Result<()> {
    for entry in fs::read_dir(dir)? {
        let path = entry?.path();

        let Some(name) = path.strip_prefix(root)?.to_str().map(str::to_string) else {
            continue;
        };

        let metadata = fs::symlink_metadata(&path)?;
        let mode = metadata.permissions().mode() & 0o777;

        if metadata.is_dir() {
            announce(name, mode, Content::Folder, out)?;
            folder(root, &path, out)?;
        } else if hard_link(&path) {
            continue;
        } else if metadata.is_file() {
            file(name, &path, out)?;
        } else if metadata.is_symlink() {
            link(root, name, &path, out)?;
        }
    }

    Ok(())
}

fn link(root: &Path, name: String, path: &Path, out: &mut impl Write) -> Result<()> {
    let target = fs::read_link(path)?;

    if hard_link(&target) {
        return match path.canonicalize() {
            Ok(real) if real.starts_with(root) && real.is_file() => file(name, &real, out),
            _ => Ok(()),
        };
    }

    if !stays_inside(&name, &target) {
        return Ok(());
    }

    let target = target.to_string_lossy().into_owned();

    announce(name, 0, Content::Link { target }, out)
}

fn hard_link(path: &Path) -> bool {
    path.file_name().is_some_and(|name| name.to_string_lossy().starts_with(HARD_LINK))
}

fn announce(path: String, mode: u32, content: Content, out: &mut impl Write) -> Result<()> {
    wire::write(
        out,
        Kind::Entry,
        &serde_json::to_vec(&Entry {
            path,
            mode,
            content,
        })?,
    )
}

fn file(name: String, path: &Path, out: &mut impl Write) -> Result<()> {
    let file = File::open(path).with_context(|| name.clone())?;
    let metadata = file.metadata()?;
    let size = metadata.len();

    announce(name.clone(), metadata.permissions().mode() & 0o777, Content::File { size }, out)?;

    let mut rest = file.take(size);
    let mut buffer = vec![0; CHUNK];
    let mut sent = 0;

    while sent < size {
        let count = rest.read(&mut buffer)?;

        if count == 0 {
            bail!("{name} became shorter while it was read");
        }

        wire::write(out, Kind::Data, &buffer[..count])?;
        sent += count as u64;
    }

    Ok(())
}

/// Whether a link at `name` can only lead to something in the same folder tree.
fn stays_inside(name: &str, target: &Path) -> bool {
    let mut up = 0;
    let mut down = false;

    for part in target.components() {
        match part {
            Component::ParentDir if !down => up += 1,
            Component::Normal(_) => down = true,
            Component::CurDir => {}
            _ => return false,
        }
    }

    down && up < Path::new(name).components().count()
}

/// Deletes what is in `root`, without following links.
pub fn clear(root: &Path) -> Result<()> {
    for entry in fs::read_dir(root)? {
        let path = entry?.path();

        if fs::symlink_metadata(&path)?.is_dir() {
            fs::remove_dir_all(&path)?;
        } else {
            fs::remove_file(&path)?;
        }
    }

    Ok(())
}

/// Writes the files that the other side sends, and nothing outside `root`, whatever it says.
pub struct Receiver {
    root: PathBuf,
    open: Option<(File, u64)>,
}

impl Receiver {
    pub fn new(root: &Path) -> Self {
        Self {
            root: root.to_path_buf(),
            open: None,
        }
    }

    pub fn entry(&mut self, body: &[u8]) -> Result<()> {
        self.finish()?;

        let entry: Entry = serde_json::from_slice(body)?;
        let path = self.place(&entry.path)?;

        match entry.content {
            Content::Folder => DirBuilder::new().mode(entry.mode & 0o777 | 0o700).create(&path)?,

            Content::File { size } => {
                let mode = entry.mode & 0o777 | 0o600;
                let file = OpenOptions::new().write(true).create_new(true).mode(mode).open(&path)?;

                self.open = Some((file, size));
            }

            Content::Link { target } => {
                if !stays_inside(&entry.path, Path::new(&target)) {
                    bail!("the link {:?} leads outside the work folder", entry.path);
                }

                symlink(target, &path)?;
            }
        }

        Ok(())
    }

    pub fn data(&mut self, body: &[u8]) -> Result<()> {
        let Some((file, rest)) = self.open.as_mut().filter(|(_, rest)| body.len() as u64 <= *rest) else {
            bail!("more bytes than the file has");
        };

        file.write_all(body)?;
        *rest -= body.len() as u64;

        Ok(())
    }

    pub fn finish(&mut self) -> Result<()> {
        if self.open.take().is_some_and(|(_, rest)| rest > 0) {
            bail!("a file did not come whole");
        }

        Ok(())
    }

    /// The path of a new file, whose folders must be real ones.
    fn place(&self, name: &str) -> Result<PathBuf> {
        let parts: Vec<_> = Path::new(name).components().collect();

        let Some((last, folders)) = parts.split_last().filter(|_| parts.iter().all(|part| matches!(part, Component::Normal(_))))
        else {
            bail!("unsafe file name {name:?}");
        };

        let mut path = self.root.clone();

        for part in folders {
            path.push(part);

            if !fs::symlink_metadata(&path)?.is_dir() {
                bail!("{name:?} is not in a folder");
            }
        }

        path.push(last);

        Ok(path)
    }
}
