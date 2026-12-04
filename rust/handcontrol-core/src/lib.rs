//! Nhân xử lý ảnh/bàn tay của HandControl, viết bằng Rust, gọi từ Kotlin qua JNI.
//!
//! Nguyên tắc: **mỗi hàm đều có bản Kotlin dự phòng**. Nếu thư viện không nạp được
//! (máy khác ABI, chưa build), app vẫn chạy bằng đường Kotlin như trước.

use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray};
use jni::sys::{jboolean, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::cell::RefCell;

thread_local! {
    static BUF_Y: RefCell<Vec<u8>> = const { RefCell::new(Vec::new()) };
    static BUF_U: RefCell<Vec<u8>> = const { RefCell::new(Vec::new()) };
    static BUF_V: RefCell<Vec<u8>> = const { RefCell::new(Vec::new()) };
}

/// YUV_420_888 (3 plane) → ARGB_8888, ghi vào mảng int dùng lại.
/// Trả về số pixel đã ghi (0 nếu tham số không hợp lệ).
#[no_mangle]
pub extern "system" fn Java_vn_duymoicode_handcontrol_rust_RustBridge_nativeYuvToArgb(
    mut env: JNIEnv,
    _class: JClass,
    y: JByteArray,
    y_stride: jint,
    u: JByteArray,
    u_stride: jint,
    u_pixel_stride: jint,
    v: JByteArray,
    v_stride: jint,
    v_pixel_stride: jint,
    width: jint,
    height: jint,
    out: JIntArray,
) -> jint {
    let (w, h) = (width as usize, height as usize);
    if w == 0 || h == 0 {
        return 0;
    }
    let out_len = env.get_array_length(&out).unwrap_or(0) as usize;
    if out_len < w * h {
        return 0;
    }

    // Sao chép plane vào buffer tái sử dụng (mỗi thread), tránh cấp phát mỗi khung.
    let y_len = env.get_array_length(&y).unwrap_or(0) as usize;
    let u_len = env.get_array_length(&u).unwrap_or(0) as usize;
    let v_len = env.get_array_length(&v).unwrap_or(0) as usize;

    BUF_Y.with(|b| {
        let mut buf = b.borrow_mut();
        buf.resize(y_len, 0);
        let _ = env.get_byte_array_region(&y, 0, unsafe {
            std::slice::from_raw_parts_mut(buf.as_mut_ptr() as *mut i8, y_len)
        });
    });
    BUF_U.with(|b| {
        let mut buf = b.borrow_mut();
        buf.resize(u_len, 0);
        let _ = env.get_byte_array_region(&u, 0, unsafe {
            std::slice::from_raw_parts_mut(buf.as_mut_ptr() as *mut i8, u_len)
        });
    });
    BUF_V.with(|b| {
        let mut buf = b.borrow_mut();
        buf.resize(v_len, 0);
        let _ = env.get_byte_array_region(&v, 0, unsafe {
            std::slice::from_raw_parts_mut(buf.as_mut_ptr() as *mut i8, v_len)
        });
    });

    BUF_Y.with(|by| {
        BUF_U.with(|bu| {
            BUF_V.with(|bv| {
                let ys = by.borrow();
                let us = bu.borrow();
                let vs = bv.borrow();
                let mut pixels = vec![0i32; w * h];
                let (ys_stride, us_stride, vs_stride) =
                    (y_stride as usize, u_stride as usize, v_stride as usize);
                let (ups, vps) = (u_pixel_stride as usize, v_pixel_stride as usize);

                for row in 0..h {
                    let y_row = row * ys_stride;
                    let uv_row = (row / 2) * us_stride;
                    for col in 0..w {
                        let yv = ys.get(y_row + col).copied().unwrap_or(16) as i32;
                        let uv_col = (col / 2) * ups;
                        let vv_col = (col / 2) * vps;
                        let uv = us.get(uv_row + uv_col).copied().unwrap_or(128) as i32;
                        let vv = vs.get(uv_row + vv_col).copied().unwrap_or(128) as i32;

                        let c = (yv - 16).max(0);
                        let d = uv - 128;
                        let e = vv - 128;
                        let r = ((298 * c + 409 * e + 128) >> 8).clamp(0, 255);
                        let g = ((298 * c - 100 * d - 208 * e + 128) >> 8).clamp(0, 255);
                        let b = ((298 * c + 516 * d + 128) >> 8).clamp(0, 255);
                        pixels[row * w + col] =
                            0xFF00_0000u32 as i32 | (r << 16) | (g << 8) | b;
                    }
                }
                let _ = env.set_int_array_region(&out, 0, &pixels);
            })
        })
    });

    (w * h) as jint
}

#[inline]
fn d(px: &[f32], a: usize, b: usize) -> f32 {
    let dx = px[a * 2] - px[b * 2];
    let dy = px[a * 2 + 1] - px[b * 2 + 1];
    (dx * dx + dy * dy).sqrt()
}

/// Tính vị trí con trỏ (tâm 3 đầu ngón) + 4 tỉ lệ khép ngón.
/// out = [x, y, indexRatio, middleRatio, ringRatio, pinkyRatio]
#[no_mangle]
pub extern "system" fn Java_vn_duymoicode_handcontrol_rust_RustBridge_nativePointer(
    mut env: JNIEnv,
    _class: JClass,
    points: JFloatArray,
    out: JFloatArray,
) -> jboolean {
    let len = env.get_array_length(&points).unwrap_or(0) as usize;
    if len < 42 {
        return JNI_FALSE;
    }
    let mut px = vec![0f32; 42];
    if env.get_float_array_region(&points, 0, &mut px).is_err() {
        return JNI_FALSE;
    }
    let mut o = [0f32; 6];

    // Tâm bàn tay = trung điểm đầu ngón cái (4), giữa (12), út (20).
    o[0] = (px[8] + px[24] + px[40]) / 3.0;
    o[1] = (px[9] + px[25] + px[41]) / 3.0;

    let palm = d(&px, 5, 17).max(1e-4);
    o[2] = d(&px, 4, 8) / palm;
    o[3] = d(&px, 4, 12) / palm;
    o[4] = d(&px, 4, 16) / palm;
    o[5] = d(&px, 4, 20) / palm;

    if env.set_float_array_region(&out, 0, &o).is_err() {
        return JNI_FALSE;
    }
    JNI_TRUE
}

/// Bàn tay xoè (giống OpenPalmDetector của Kotlin).
#[no_mangle]
pub extern "system" fn Java_vn_duymoicode_handcontrol_rust_RustBridge_nativePalmOpen(
    mut env: JNIEnv,
    _class: JClass,
    points: JFloatArray,
) -> jboolean {
    let len = env.get_array_length(&points).unwrap_or(0) as usize;
    if len < 42 {
        return JNI_FALSE;
    }
    let mut px = vec![0f32; 42];
    if env.get_float_array_region(&points, 0, &mut px).is_err() {
        return JNI_FALSE;
    }

    let palm = d(&px, 5, 17);
    if palm < 0.055 {
        return JNI_FALSE;
    }
    let extended = |tip: usize, pip: usize, mcp: usize| -> bool {
        d(&px, 0, tip) > d(&px, 0, pip) * 1.08 && d(&px, mcp, tip) > d(&px, mcp, pip) * 1.15
    };
    let mut count = 0;
    if extended(8, 6, 5) {
        count += 1;
    }
    if extended(12, 10, 9) {
        count += 1;
    }
    if extended(16, 14, 13) {
        count += 1;
    }
    if extended(20, 18, 17) {
        count += 1;
    }
    if d(&px, 4, 17) > d(&px, 2, 17) * 1.12 {
        count += 1;
    }
    let spread = d(&px, 8, 20) / palm;
    if count >= 4 && spread >= 1.05 {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
