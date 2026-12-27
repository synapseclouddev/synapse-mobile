use std::os::fd::FromRawFd;
use std::os::unix::net::UnixStream;

use jni::objects::{JClass, JObjectArray, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;

use crate::server::{self, Sandbox};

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

/// Takes the socket over, runs one command and answers what went wrong, or an empty text.
#[no_mangle]
pub extern "system" fn Java_dev_synapsecloud_synapse_linux_Commands_serve(
    mut env: JNIEnv,
    _class: JClass,
    socket: jint,
    program: JObjectArray,
    variables: JObjectArray,
    works: JString,
    caches: JString,
) -> jstring {
    let stream = unsafe { UnixStream::from_raw_fd(socket) };

    let sandbox = Sandbox {
        program: texts(&mut env, &program),
        variables: texts(&mut env, &variables)
            .iter()
            .filter_map(|line| line.split_once('='))
            .map(|(name, value)| (name.to_string(), value.to_string()))
            .collect(),
        works: text(&mut env, &works).into(),
        caches: text(&mut env, &caches).into(),
    };

    let problem = server::serve(stream, &sandbox).err().map(|error| format!("{error:#}")).unwrap_or_default();

    env.new_string(problem).map_or(std::ptr::null_mut(), |text| text.into_raw())
}
