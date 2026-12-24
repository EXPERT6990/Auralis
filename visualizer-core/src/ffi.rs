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

#[cfg(not(target_os = "android"))]
mod desktop_c_abi {
    use std::ffi::CStr;
    use std::os::raw::c_char;

    use crate::offscreen::OffscreenRenderer;
    use crate::params::NcsParams;

    #[unsafe(no_mangle)]
    pub extern "C" fn auralis_offscreen_create(width: u32, height: u32) -> *mut OffscreenRenderer {
        match OffscreenRenderer::new(width, height) {
            Ok(renderer) => Box::into_raw(Box::new(renderer)),
            Err(err) => {
                eprintln!("auralis_offscreen_create failed: {err}");
                std::ptr::null_mut()
            }
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "C" fn auralis_offscreen_resize(
        handle: *mut OffscreenRenderer,
        width: u32,
        height: u32,
    ) {
        if handle.is_null() {
            return;
        }
        unsafe {
            (*handle).resize(width, height);
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "C" fn auralis_offscreen_update_params_json(
        handle: *mut OffscreenRenderer,
        json_ptr: *const c_char,
    ) {
        if handle.is_null() || json_ptr.is_null() {
            return;
        }
        unsafe {
            if let Ok(text) = CStr::from_ptr(json_ptr).to_str()
                && let Ok(params) = serde_json::from_str::<NcsParams>(text)
            {
                (*handle).update_params(params);
            }
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "C" fn auralis_offscreen_set_playing(
        handle: *mut OffscreenRenderer,
        is_playing: bool,
    ) {
        if handle.is_null() {
            return;
        }
        unsafe {
            (*handle).set_playing(is_playing);
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "C" fn auralis_offscreen_set_demo_audio(
        handle: *mut OffscreenRenderer,
        enabled: bool,
    ) {
        if handle.is_null() {
            return;
        }
        unsafe {
            (*handle).set_demo_audio(enabled);
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "C" fn auralis_offscreen_render_rgba(
        handle: *mut OffscreenRenderer,
        out_ptr: *mut u8,
        out_len: usize,
    ) -> i32 {
        if handle.is_null() || out_ptr.is_null() {
            return 0;
        }
        unsafe {
            let slice = std::slice::from_raw_parts_mut(out_ptr, out_len);
            match (*handle).render_rgba(slice) {
                Ok(()) => 1,
                Err(_) => 0,
            }
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "C" fn auralis_offscreen_get_energy(handle: *mut OffscreenRenderer) -> f32 {
        if handle.is_null() {
            return 0.0;
        }
        unsafe { (*handle).last_energy() }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "C" fn auralis_offscreen_destroy(handle: *mut OffscreenRenderer) {
        if !handle.is_null() {
            unsafe {
                let _ = Box::from_raw(handle);
            }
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
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeSetPlaying(
        _env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        handle: jni_sys::jlong,
        is_playing: jni_sys::jboolean,
    ) {
        if handle == 0 {
            return;
        }
        unsafe {
            let renderer = &*(handle as *const AndroidSurfaceRenderer);
            renderer.set_playing(is_playing);
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativePushPcm(
        env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        handle: jni_sys::jlong,
        pcm_arr: jni_sys::jshortArray,
        count: jni_sys::jint,
    ) {
        if handle == 0 || env.is_null() || pcm_arr.is_null() || count <= 0 {
            return;
        }
        unsafe {
            let arr_len = ((**env).v1_1.GetArrayLength)(env, pcm_arr.cast()).max(0) as usize;
            let n = (count as usize).min(arr_len);
            if n == 0 {
                return;
            }
            let elems = ((**env).v1_1.GetShortArrayElements)(env, pcm_arr, std::ptr::null_mut());
            if elems.is_null() {
                return;
            }
            let slice = std::slice::from_raw_parts(elems, n);
            let floats: Vec<f32> = slice.iter().map(|&s| s as f32 / 32768.0_f32).collect();
            ((**env).v1_1.ReleaseShortArrayElements)(env, pcm_arr, elems, 2);

            let renderer = &*(handle as *const AndroidSurfaceRenderer);
            renderer.push_pcm(&floats);
        }
    }

    #[unsafe(no_mangle)]
    pub unsafe extern "system" fn Java_dev_auralis_android_NativeVisualizerBridge_nativeRendererStatus(
        env: *mut jni_sys::JNIEnv,
        _class: jni_sys::jclass,
        handle: jni_sys::jlong,
    ) -> jni_sys::jstring {
        if env.is_null() || unsafe { (*env).is_null() } {
            return std::ptr::null_mut();
        }
        let msg = if handle == 0 {
            "Surface stopped".to_string()
        } else {
            unsafe { (&*(handle as *const AndroidSurfaceRenderer)).status() }
        };
        let c_msg = CString::new(msg.replace('\0', " ")).unwrap_or_else(|_| CString::new("error").unwrap());
        unsafe { ((**env).v1_1.NewStringUTF)(env, c_msg.as_ptr()) }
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
