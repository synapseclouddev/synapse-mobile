//! Stands in for `sh` beside the agent: gives a command the variables of its task, without those of the app, and becomes
//! the program that runs it in Debian.
#![cfg(unix)]

use std::collections::BTreeMap;
use std::os::unix::process::CommandExt;
use std::process::{Command, ExitCode};

use anyhow::{bail, Context, Result};

const CACHE: &str = "SYNAPSE_CACHE";
const CACHE_DIR: &str = "/cache";

/// How the names begin that Android sets for every app, and those that only the app may set.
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

/// The variables of the task. `path` is the search path of the app.
fn task(variables: impl Iterator<Item = (String, String)>, path: &str) -> BTreeMap<String, String> {
    variables
        .filter(|(name, value)| match name.as_str() {
            "PATH" => value != path,
            "HOME" | "TMPDIR" => value != "/" && !value.starts_with("/data/"),
            _ => !PRIVATE.iter().any(|private| name.starts_with(private)),
        })
        .collect()
}

/// `args` are the search path of the app, the variables of Debian as `NAME=VALUE`, `--` and the program with its arguments.
fn command(args: &[String], variables: impl Iterator<Item = (String, String)>) -> Result<Command> {
    let [path, rest @ ..] = args else {
        bail!("the search path of the app is missing");
    };

    let end = rest.iter().position(|arg| arg == "--").context("no program follows the variables")?;

    let [program, arguments @ ..] = &rest[end + 1..] else {
        bail!("no program runs the command");
    };

    let mut command = Command::new(program);
    let mut variables = task(variables, path);

    if let Some(folder) = variables.get(CACHE).filter(|folder| folder.starts_with('/')).cloned() {
        for value in variables.values_mut() {
            if let Some(inside) = value.strip_prefix(folder.as_str()) {
                *value = format!("{CACHE_DIR}{inside}");
            }
        }

        command.arg("-b").arg(format!("{folder}:{CACHE_DIR}"));
    }

    command.args(arguments).env_clear().envs(rest[..end].iter().filter_map(|variable| variable.split_once('='))).envs(variables);

    Ok(command)
}

fn run() -> Result<()> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let variables = std::env::vars_os().filter_map(|(name, value)| Some((name.into_string().ok()?, value.into_string().ok()?)));

    Err(command(&args, variables)?.exec()).context("the command did not start")
}

fn main() -> ExitCode {
    if let Err(error) = run() {
        eprintln!("Synapse Linux: {error:#}");
    }

    ExitCode::from(125)
}

#[cfg(test)]
mod tests {
    use super::*;

    const APP_PATH: &str = "/system/bin";

    fn printed(debian: &[&str], line: &str, variables: &[(&str, &str)]) -> String {
        let args: Vec<_> = [&[APP_PATH], debian, &["--", "/bin/sh", "-c", line]].concat().into_iter().map(String::from).collect();
        let variables = variables.iter().map(|(name, value)| (name.to_string(), value.to_string()));
        let output = command(&args, variables).unwrap().output().unwrap();

        String::from_utf8(output.stdout).unwrap()
    }

    #[test]
    fn a_command_gets_the_variables_of_its_task_and_not_those_of_the_app() {
        let text = printed(
            &["PATH=/usr/bin:/bin", "HOME=/root", "PROOT_LOADER=/loader"],
            "env",
            &[
                ("PATH", APP_PATH),
                ("HOME", "/data/user/0/app"),
                ("ANDROID_ROOT", "/system"),
                ("LD_PRELOAD", "/evil.so"),
                ("PROOT_LOADER", "/evil"),
                ("SYNAPSE_TOKEN", "secret"),
                ("GIVEN", "yes"),
            ],
        );

        for line in ["PATH=/usr/bin:/bin", "HOME=/root", "PROOT_LOADER=/loader", "GIVEN=yes"] {
            assert!(text.lines().any(|found| found == line), "{line} is not in {text}");
        }

        for name in ["ANDROID_ROOT", "LD_PRELOAD", "SYNAPSE_TOKEN", "/evil"] {
            assert!(!text.contains(name), "{text}");
        }
    }

    #[test]
    fn a_task_may_set_its_own_path_and_home() {
        let text =
            printed(&["PATH=/usr/bin:/bin", "HOME=/root"], "echo $PATH $HOME", &[("PATH", "/work/bin:/bin"), ("HOME", "/work")]);

        assert_eq!(text, "/work/bin:/bin /work\n");
    }

    #[test]
    fn the_cache_of_a_task_is_one_folder_in_debian() {
        let args = [APP_PATH, "HOME=/root", "--", "proot", "-0"].map(String::from);
        let variables = [("SYNAPSE_CACHE", "/data/app/cache/data"), ("PIP_CACHE_DIR", "/data/app/cache/data/pip")]
            .map(|(name, value)| (name.to_string(), value.to_string()));

        let command = command(&args, variables.into_iter()).unwrap();
        let arguments: Vec<_> = command.get_args().collect();
        let given: BTreeMap<_, _> =
            command.get_envs().filter_map(|(name, value)| Some((name.to_str()?, value?.to_str()?))).collect();

        assert_eq!(command.get_program(), "proot");
        assert_eq!(arguments, ["-b", "/data/app/cache/data:/cache", "-0"]);
        assert_eq!(given["SYNAPSE_CACHE"], "/cache");
        assert_eq!(given["PIP_CACHE_DIR"], "/cache/pip");
    }

    #[test]
    fn a_call_without_a_program_is_refused() {
        for args in [&[][..], &[APP_PATH], &[APP_PATH, "HOME=/root", "--"]] {
            let args: Vec<_> = args.iter().map(|arg| arg.to_string()).collect();

            assert!(command(&args, std::iter::empty()).is_err(), "{args:?}");
        }
    }
}
