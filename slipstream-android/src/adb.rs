//! `io.github.cfraz89.slipstream.Adb`: the phone's own adbd, for starting the shell server.

use std::path::Path;

use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};

use crate::string;

const HOST: &str = "127.0.0.1";

fn key(env: &mut JNIEnv, path: &JString) -> eyre::Result<slipstream_adb::Key> {
    let path = string(env, path).ok_or_else(|| eyre::eyre!("no key path"))?;
    slipstream_adb::Key::load_or_create(Path::new(&path))
}

/// Null once paired, else why not.
#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_cfraz89_slipstream_Adb_pair(
    mut env: JNIEnv,
    _class: JClass,
    key_path: JString,
    port: jint,
    code: JString,
    name: JString,
) -> jstring {
    let result = (|| {
        let key = key(&mut env, &key_path)?;
        let code = string(&mut env, &code).unwrap_or_default();
        let name = string(&mut env, &name).unwrap_or_default();
        slipstream_adb::pair(&key, HOST, port as u16, code.trim(), &name)
    })();
    match result {
        Ok(()) => std::ptr::null_mut(),
        Err(e) => env.new_string(format!("{e:#}")).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
    }
}

/// Null once adbd is restarting on [tcp_port], else why not.
#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_cfraz89_slipstream_Adb_tcpip(
    mut env: JNIEnv,
    _class: JClass,
    key_path: JString,
    port: jint,
    tcp_port: jint,
) -> jstring {
    let result = key(&mut env, &key_path).and_then(|key| slipstream_adb::tcpip(&key, HOST, port as u16, tcp_port as u16));
    match result {
        Ok(()) => std::ptr::null_mut(),
        Err(e) => env.new_string(format!("{e:#}")).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
    }
}

/// The command's output; throws IOException where adbd can't be reached or refuses.
#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_cfraz89_slipstream_Adb_shell(
    mut env: JNIEnv,
    _class: JClass,
    key_path: JString,
    port: jint,
    command: JString,
) -> jstring {
    let result = (|| {
        let key = key(&mut env, &key_path)?;
        let command = string(&mut env, &command).unwrap_or_default();
        slipstream_adb::shell(&key, HOST, port as u16, &command)
    })();
    match result.and_then(|out| Ok(env.new_string(out)?)) {
        Ok(s) => s.into_raw(),
        Err(e) => {
            let _ = env.throw_new("java/io/IOException", format!("{e:#}"));
            std::ptr::null_mut()
        }
    }
}
