pub mod format;

use jni::errors::{Result as JniResult, ThrowRuntimeExAndDefault};
use jni::objects::{JByteArray, JObject, JString};
use jni::sys::{jlong, jstring};
use jni::EnvUnowned;
use serde_json::json;

fn json_out(env: &mut jni::Env, text: String) -> jstring {
    match env.new_string(text) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeProbe<
    'local,
>(
    mut unowned: EnvUnowned<'local>,
    _this: JObject<'local>,
    head: JByteArray<'local>,
    tail: JByteArray<'local>,
    total: jlong,
) -> jstring {
    unowned
        .with_env(|env| -> JniResult<jstring> {
            let head_bytes = env.convert_byte_array(&head)?;
            let tail_bytes = env.convert_byte_array(&tail)?;
            let content_length = if total < 0 { 0 } else { total as u64 };
            let payload = match format::probe(&head_bytes, &tail_bytes, content_length) {
                Some(probe) => format::probe_json(&probe),
                None => json!({ "encrypted": false }).to_string(),
            };
            Ok(json_out(env, payload))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeOpen<
    'local,
>(
    mut unowned: EnvUnowned<'local>,
    _this: JObject<'local>,
    probe: JString<'local>,
    ekey_override: JString<'local>,
) -> jstring {
    unowned
        .with_env(|env| -> JniResult<jstring> {
            let probe_json = env.get_string(&probe)?.to_string();
            let override_key = if ekey_override.is_null() {
                None
            } else {
                Some(env.get_string(&ekey_override)?.to_string())
            };
            let payload = match format::open(&probe_json, override_key.as_deref()) {
                Ok(decoder) => {
                    let handle = Box::into_raw(Box::new(decoder)) as jlong;
                    json!({ "handle": handle }).to_string()
                }
                Err(message) => json!({ "error": message }).to_string(),
            };
            Ok(json_out(env, payload))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeDecrypt<
    'local,
>(
    mut unowned: EnvUnowned<'local>,
    _this: JObject<'local>,
    handle: jlong,
    buffer: JByteArray<'local>,
    offset: jlong,
) {
    if handle == 0 {
        return;
    }
    unowned
        .with_env(|env| -> JniResult<()> {
            let mut data = env.convert_byte_array(&buffer)?;
            let decoder = unsafe { &*(handle as *const format::Decoder) };
            decoder.decrypt(&mut data, if offset < 0 { 0 } else { offset as u64 });
            let signed: Vec<i8> = data.iter().map(|b| *b as i8).collect();
            env.set_byte_array_region(&buffer, 0, &signed)?;
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>();
}

#[no_mangle]
pub extern "system" fn Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeDestroy<
    'local,
>(
    _unowned: EnvUnowned<'local>,
    _this: JObject<'local>,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut format::Decoder));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeFormats<
    'local,
>(
    mut unowned: EnvUnowned<'local>,
    _this: JObject<'local>,
) -> jstring {
    unowned
        .with_env(|env| -> JniResult<jstring> { Ok(json_out(env, format::formats_json())) })
        .resolve::<ThrowRuntimeExAndDefault>()
}
