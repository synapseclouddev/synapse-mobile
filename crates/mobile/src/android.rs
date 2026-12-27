use std::path::PathBuf;

use jni::objects::{JClass, JObjectArray, JString};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;

use crate::Options;

fn text(env: &mut JNIEnv, value: &JString) -> String {
    env.get_string(value).map(Into::into).unwrap_or_default()
}

fn texts(env: &mut JNIEnv, values: &JObjectArray) -> Vec<String> {
    let count = env.get_array_length(values).unwrap_or_default();

    (0..count)
        .filter_map(|index| {
            let value = env.get_object_array_element(values, index).ok()?;

            Some(text(env, &JString::from(value)))
        })
        .collect()
}

#[no_mangle]
pub extern "system" fn Java_dev_synapsecloud_synapse_Agent_start(
    mut env: JNIEnv,
    _class: JClass,
    server: JString,
    token: JString,
    name: JString,
    device: JString,
    on_battery: jboolean,
    concurrency: jint,
    memory_mb: jint,
    key_file: JString,
    work_dir: JString,
    shell: JObjectArray,
) {
    let shell = texts(&mut env, &shell);

    crate::start(Options {
        server: text(&mut env, &server),
        token: text(&mut env, &token),
        name: text(&mut env, &name),
        device: text(&mut env, &device),
        on_battery: on_battery != 0,
        concurrency: concurrency.max(1) as usize,
        memory_mb: memory_mb.max(1) as u64,
        key_file: PathBuf::from(text(&mut env, &key_file)),
        work_dir: PathBuf::from(text(&mut env, &work_dir)),
        shell,
    });
}

#[no_mangle]
pub extern "system" fn Java_dev_synapsecloud_synapse_Agent_setPaused(_env: JNIEnv, _class: JClass, paused: jboolean) {
    crate::set_paused(paused != 0);
}

#[no_mangle]
pub extern "system" fn Java_dev_synapsecloud_synapse_Agent_setOnBattery(_env: JNIEnv, _class: JClass, on_battery: jboolean) {
    crate::set_on_battery(on_battery != 0);
}

#[no_mangle]
pub extern "system" fn Java_dev_synapsecloud_synapse_Agent_stop(_env: JNIEnv, _class: JClass) {
    crate::stop();
}

#[no_mangle]
pub extern "system" fn Java_dev_synapsecloud_synapse_Agent_status(env: JNIEnv, _class: JClass) -> jstring {
    env.new_string(crate::status()).map_or(std::ptr::null_mut(), |text| text.into_raw())
}
