use std::io::{ErrorKind, Read, Write};

use anyhow::{bail, Result};
use serde::{Deserialize, Serialize};

pub const CHUNK: usize = 64 << 10;
const MAX_FRAME: usize = 8 << 20;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(u8)]
pub enum Kind {
    /// A file, folder or link of the work folder.
    Entry = 1,
    /// The next bytes of the last file.
    Data = 2,
    /// The command, after its files.
    Start = 3,
    /// What the command prints.
    Output = 4,
    /// The command has ended, and its files follow.
    Ended = 5,
    /// The exit code, after the files.
    Exit = 6,
}

#[derive(Serialize, Deserialize)]
pub struct Start {
    pub args: Vec<String>,
    pub variables: Vec<(String, String)>,
    /// The name of the folder that stays between commands.
    pub cache: Option<String>,
}

impl Kind {
    fn of(byte: u8) -> Option<Self> {
        [Self::Entry, Self::Data, Self::Start, Self::Output, Self::Ended, Self::Exit].into_iter().find(|kind| *kind as u8 == byte)
    }
}

pub fn write(out: &mut impl Write, kind: Kind, body: &[u8]) -> Result<()> {
    if body.len() > MAX_FRAME {
        bail!("the command or its variables are too long");
    }

    let mut frame = Vec::with_capacity(body.len() + 5);
    frame.push(kind as u8);
    frame.extend((body.len() as u32).to_le_bytes());
    frame.extend(body);
    out.write_all(&frame)?;

    Ok(())
}

/// The next frame, or nothing when the other side closed the socket between two of them.
pub fn read(input: &mut impl Read) -> Result<Option<(Kind, Vec<u8>)>> {
    let mut first = [0];

    loop {
        match input.read(&mut first) {
            Ok(0) => return Ok(None),
            Ok(_) => break,
            Err(error) if error.kind() == ErrorKind::Interrupted => {}
            Err(error) => return Err(error.into()),
        }
    }

    let Some(kind) = Kind::of(first[0]) else {
        bail!("unknown message {}", first[0]);
    };

    let mut length = [0; 4];
    input.read_exact(&mut length)?;

    let length = u32::from_le_bytes(length) as usize;

    if length > MAX_FRAME {
        bail!("a message of {length} bytes is too long");
    }

    let mut body = vec![0; length];
    input.read_exact(&mut body)?;

    Ok(Some((kind, body)))
}
