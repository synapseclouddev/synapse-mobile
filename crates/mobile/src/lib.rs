use std::path::PathBuf;
use std::sync::{Arc, Mutex, MutexGuard};
use std::thread;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;
use serde_json::json;
use synapse_agent::{Config, Control};

static RUNNING: Mutex<Option<Arc<Control>>> = Mutex::new(None);

fn running() -> MutexGuard<'static, Option<Arc<Control>>> {
    RUNNING.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
}

fn text(env: &mut JNIEnv, value: &JString) -> String {
    env.get_string(value).map(Into::into).unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_io_actionplatform_synapse_Agent_start(
    mut env: JNIEnv,
    _class: JClass,
    server: JString,
    token: JString,
    name: JString,
    concurrency: jint,
    memory_mb: jint,
    key_file: JString,
    work_dir: JString,
) {
    let control = Arc::new(Control::default());
    control.set_paused(true);

    let config = Config {
        server: text(&mut env, &server),
        token: text(&mut env, &token),
        name: Some(text(&mut env, &name)),
        concurrency: Some(concurrency.max(1) as usize),
        allow_shell: false,
        labels: vec!["mobile".into()],
        taints: Vec::new(),
        key_file: Some(PathBuf::from(text(&mut env, &key_file))),
        work_dir: Some(PathBuf::from(text(&mut env, &work_dir))),
        memory_mb: Some(memory_mb.max(1) as u64),
        control: control.clone(),
    };

    if let Some(previous) = running().replace(control.clone()) {
        previous.stop();
    }

    thread::spawn(move || {
        if let Err(error) = synapse_agent::run(config) {
            control.fail(format!("{error:#}"));
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_io_actionplatform_synapse_Agent_setPaused(_env: JNIEnv, _class: JClass, paused: jboolean) {
    if let Some(control) = running().as_ref() {
        control.set_paused(paused != 0);
    }
}

#[no_mangle]
pub extern "system" fn Java_io_actionplatform_synapse_Agent_stop(_env: JNIEnv, _class: JClass) {
    if let Some(control) = running().take() {
        control.stop();
    }
}

#[no_mangle]
pub extern "system" fn Java_io_actionplatform_synapse_Agent_status(env: JNIEnv, _class: JClass) -> jstring {
    let status = running().as_ref().map(|control| control.status()).unwrap_or_default();

    let text = json!({
        "joined": status.joined,
        "running": status.running,
        "completed": status.completed,
        "failed": status.failed,
        "message": status.message,
    });

    env.new_string(text.to_string()).map_or(std::ptr::null_mut(), |text| text.into_raw())
}
