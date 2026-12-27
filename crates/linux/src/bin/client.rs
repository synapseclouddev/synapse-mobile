use std::os::unix::net::UnixStream;
use std::path::Path;
use std::process::ExitCode;

use anyhow::{bail, Context, Result};
use synapse_linux::client;

fn run() -> Result<i32> {
    let args: Vec<String> = std::env::args().collect();

    let [_, socket, path, args @ ..] = args.as_slice() else {
        bail!("this program takes a socket, the search path of the app and the arguments of sh");
    };

    let stream = UnixStream::connect(socket).context("cannot reach the app")?;
    let variables = std::env::vars_os().filter_map(|(name, value)| Some((name.into_string().ok()?, value.into_string().ok()?)));
    let start = client::start(args.to_vec(), variables, path);

    client::run(stream, &start, Path::new("."), &mut std::io::stdout())
}

fn main() -> ExitCode {
    match run() {
        Ok(code) => ExitCode::from(code as u8),
        Err(error) => {
            eprintln!("Synapse Linux: {error:#}");

            ExitCode::from(125)
        }
    }
}
