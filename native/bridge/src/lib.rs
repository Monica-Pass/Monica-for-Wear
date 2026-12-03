use jni::{JNIEnv, objects::{JClass, JString}, sys::jstring};

#[no_mangle]
pub extern "system" fn Java_ru_monica_wear_sync_NativeLan_nativeRequest(
    mut env: JNIEnv, _class: JClass, input: JString,
) -> jstring {
    let request: String = match env.get_string(&input) {
        Ok(value) => value.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    env.new_string(monica_lan_sync::request_json(&request))
        .map(|value| value.into_raw()).unwrap_or(std::ptr::null_mut())
}
