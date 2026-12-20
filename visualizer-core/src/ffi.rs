use std::ffi::CString;
use std::os::raw::c_char;

/// Minimal C ABI placeholder for Desktop FFM/JNA integration.
#[unsafe(no_mangle)]
pub extern "C" fn auralis_core_version() -> *mut c_char {
    CString::new(env!("CARGO_PKG_VERSION"))
        .expect("version string contains no null byte")
        .into_raw()
}

/// Frees a C string allocated by this library.
///
/// # Safety
/// `ptr` must be a valid pointer previously returned by `auralis_core_version` (or null).
#[unsafe(no_mangle)]
pub unsafe extern "C" fn auralis_string_free(ptr: *mut c_char) {
    if !ptr.is_null() {
        unsafe {
            let _ = CString::from_raw(ptr);
        }
    }
}

#[cfg(target_os = "android")]
mod android_jni {
    use std::ffi::{CStr, CString};

    use crate::android_surface::AndroidSurfaceRenderer;
    use crate::audio::{AudioFrame, SPECTRUM_BINS};
    use crate::params::NcsParams;

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeCoreVersion(
        env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
    ) -> jni_sys::jstring {
        let version = CString::new(env!("CARGO_PKG_VERSION"))
            .expect("version string contains no null byte");
        unsafe {
            if env.is_null() || (*env).is_null() {
                return std::ptr::null_mut();
            }
            ((**env).v1_1.NewStringUTF)(env, version.as_ptr())
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeStartSurface(
        env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        surface: jni_sys::jobject,
        width: jni_sys::jint,
        height: jni_sys::jint,
    ) -> jni_sys::jlong {
        if env.is_null() || surface.is_null() {
            return 0;
        }
        unsafe {
            let window = ndk_sys::ANativeWindow_fromSurface(env.cast(), surface.cast());
            if window.is_null() {
                return 0;
            }
            let w = if width > 0 {
                width as u32
            } else {
                ndk_sys::ANativeWindow_getWidth(window).max(1) as u32
            };
            let h = if height > 0 {
                height as u32
            } else {
                ndk_sys::ANativeWindow_getHeight(window).max(1) as u32
            };
            match AndroidSurfaceRenderer::start(window, w, h) {
                Ok(renderer) => Box::into_raw(Box::new(renderer)) as jni_sys::jlong,
                Err(_) => {
                    ndk_sys::ANativeWindow_release(window);
                    0
                }
            }
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeResizeSurface(
        _env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        handle: jni_sys::jlong,
        width: jni_sys::jint,
        height: jni_sys::jint,
    ) {
        if handle == 0 || width <= 0 || height <= 0 {
            return;
        }
        unsafe {
            let renderer = &*(handle as *const AndroidSurfaceRenderer);
            renderer.resize(width as u32, height as u32);
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeUpdateParamsJson(
        env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        handle: jni_sys::jlong,
        json: jni_sys::jstring,
    ) {
        if handle == 0 || env.is_null() || json.is_null() {
            return;
        }
        unsafe {
            let chars = ((**env).v1_1.GetStringUTFChars)(env, json, std::ptr::null_mut());
            if chars.is_null() {
                return;
            }
            if let Ok(text) = CStr::from_ptr(chars).to_str()
                && let Ok(params) = serde_json::from_str::<NcsParams>(text)
            {
                let renderer = &*(handle as *const AndroidSurfaceRenderer);
                renderer.update_params(params);
            }
            ((**env).v1_1.ReleaseStringUTFChars)(env, json, chars);
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeUpdateAudio(
        env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        handle: jni_sys::jlong,
        spectrum_arr: jni_sys::jfloatArray,
        bass: jni_sys::jfloat,
        mid: jni_sys::jfloat,
        treble: jni_sys::jfloat,
        energy: jni_sys::jfloat,
    ) {
        if handle == 0 || env.is_null() || spectrum_arr.is_null() {
            return;
        }
        unsafe {
            let len = ((**env).v1_1.GetArrayLength)(env, spectrum_arr.cast()).max(0) as usize;
            let elems = ((**env).v1_1.GetFloatArrayElements)(env, spectrum_arr, std::ptr::null_mut());
            if elems.is_null() {
                return;
            }
            let slice = std::slice::from_raw_parts(elems, len);
            let mut spectrum = [0.0f32; SPECTRUM_BINS];
            let copy_len = len.min(SPECTRUM_BINS);
            spectrum[..copy_len].copy_from_slice(&slice[..copy_len]);
            ((**env).v1_1.ReleaseFloatArrayElements)(env, spectrum_arr, elems, 2);

            let renderer = &*(handle as *const AndroidSurfaceRenderer);
            renderer.update_audio(AudioFrame {
                spectrum,
                bass,
                mid,
                treble,
                energy,
            });
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeStopSurface(
        _env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        handle: jni_sys::jlong,
    ) {
        if handle == 0 {
            return;
        }
        unsafe {
            let renderer = Box::from_raw(handle as *mut AndroidSurfaceRenderer);
            renderer.stop();
        }
    }
}
