//! The agent as each mobile app uses it: one at a time, started paused.

#[cfg(target_os = "android")]
mod android;

use std::path::PathBuf;
use std::sync::{Arc, Mutex, MutexGuard};
use std::thread;

use serde_json::json;
use synapse_agent::{Config, Control};

static RUNNING: Mutex<Option<Arc<Control>>> = Mutex::new(None);

pub struct Options {
    pub server: String,
    pub token: String,
    pub name: String,
    pub device: String,
    pub on_battery: bool,
    pub concurrency: usize,
    pub memory_mb: u64,
    pub key_file: PathBuf,
    pub work_dir: PathBuf,
    /// Takes the place of `sh`. Without it, the agent runs only WebAssembly.
    pub shell: Vec<String>,
}

fn running() -> MutexGuard<'static, Option<Arc<Control>>> {
    RUNNING.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
}

fn config(options: Options, control: Arc<Control>) -> Config {
    Config {
        server: options.server,
        token: options.token,
        name: Some(options.name),
        concurrency: Some(options.concurrency.max(1)),
        wasm_only: options.shell.is_empty(),
        containers_only: false,
        labels: vec!["mobile".into()],
        taints: Vec::new(),
        key_file: Some(options.key_file),
        work_dir: Some(options.work_dir),
        memory_mb: Some(options.memory_mb.max(1)),
        control,
    }
}

/// Starts an agent in place of the one that runs. It takes no task until `set_paused(false)`.
pub fn start(options: Options) {
    let control = Arc::new(Control::default());
    control.set_paused(true);
    control.set_on_battery(options.on_battery);

    if !options.device.is_empty() {
        control.set_device(options.device.clone());
    }

    control.set_shell(options.shell.clone());

    let config = config(options, control.clone());

    if let Some(previous) = running().replace(control.clone()) {
        previous.stop();
    }

    thread::spawn(move || {
        if let Err(error) = synapse_agent::run(config) {
            control.fail(format!("{error:#}"));
        }
    });
}

pub fn set_paused(paused: bool) {
    if let Some(control) = running().as_ref() {
        control.set_paused(paused);
    }
}

pub fn set_on_battery(on_battery: bool) {
    if let Some(control) = running().as_ref() {
        control.set_on_battery(on_battery);
    }
}

pub fn stop() {
    if let Some(control) = running().take() {
        control.stop();
    }
}

/// The state of the agent as JSON. Without an agent, every value is empty.
pub fn status() -> String {
    let status = running().as_ref().map(|control| control.status()).unwrap_or_default();

    json!({
        "joined": status.joined,
        "revoked": status.revoked,
        "replaced": status.replaced,
        "running": status.running,
        "completed": status.completed,
        "failed": status.failed,
        "message": status.message,
    })
    .to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn options(token: &str) -> Options {
        Options {
            server: "http://127.0.0.1:9".into(),
            token: token.into(),
            name: "phone".into(),
            device: "device".into(),
            on_battery: true,
            concurrency: 0,
            memory_mb: 0,
            key_file: "node.key".into(),
            work_dir: "work".into(),
            shell: Vec::new(),
        }
    }

    #[test]
    fn a_phone_runs_only_webassembly_and_shares_at_least_one_task_and_megabyte() {
        let config = config(options("token"), Arc::default());

        assert!(config.wasm_only);
        assert_eq!(config.labels, ["mobile"]);
        assert_eq!(config.concurrency, Some(1));
        assert_eq!(config.memory_mb, Some(1));
    }

    #[test]
    fn a_phone_with_a_shell_runs_commands() {
        let options = Options {
            shell: vec!["proot".into()],
            ..options("token")
        };

        assert!(!config(options, Arc::default()).wasm_only);
    }

    #[test]
    fn a_refused_start_shows_in_the_status_until_the_stop() {
        start(options("not a token"));

        let failed = (0..100).any(|_| {
            thread::sleep(std::time::Duration::from_millis(20));

            status().contains("not a cluster token")
        });

        assert!(failed, "{}", status());
        assert!(status().contains("\"revoked\":false"));
        assert!(status().contains("\"replaced\":false"));

        stop();

        assert!(status().contains("\"message\":\"\""));
    }
}
