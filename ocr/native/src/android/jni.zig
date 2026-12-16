// Copyright (C) 2026 Fleey
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

const std = @import("std");
const c = @import("ndk");
const engine = @import("engine");

const gpa = std.heap.c_allocator;

/// Panics abort with their message recorded in the crash report; Android discards stderr.
pub const panic = std.debug.FullPanic(abortWithMessage);

fn abortWithMessage(msg: []const u8, _: ?usize) noreturn {
    var text: [512:0]u8 = undefined;
    const n = @min(msg.len, text.len);
    @memcpy(text[0..n], msg[0..n]);
    text[n] = 0;
    c.android_set_abort_message(&text);
    std.process.abort();
}

const native_class = "me/fleey/ppocr/ocr/internal/NativeEngine";
const exception_class = "me/fleey/ppocr/ocr/OcrException";

const Stage = enum(c.jint) { load = 0, recognize = 1 };

var exception: c.jclass = null;
var exception_init: c.jmethodID = null;

fn jni(env: *c.JNIEnv) *const c.struct_JNINativeInterface {
    return env.*;
}

fn throw(env: *c.JNIEnv, stage: Stage, err: anyerror) void {
    const message = jni(env).NewStringUTF.?(env, @errorName(err));
    const e = jni(env).NewObject.?(env, exception, exception_init, @backingInt(stage), message);
    _ = jni(env).Throw.?(env, e);
}

// Tagged Android pointers can exceed the signed jlong range.
fn session(handle: c.jlong) *engine.Session {
    return @ptrFromInt(@as(usize, @bitCast(handle)));
}

const ByteArray = struct {
    env: *c.JNIEnv,
    array: c.jbyteArray,
    bytes: []const u8,

    fn get(env: *c.JNIEnv, array: c.jbyteArray) ByteArray {
        const len: usize = @intCast(jni(env).GetArrayLength.?(env, array));
        const p: [*]const u8 = @ptrCast(jni(env).GetByteArrayElements.?(env, array, null));
        return .{ .env = env, .array = array, .bytes = p[0..len] };
    }

    fn release(self: ByteArray) void {
        jni(self.env).ReleaseByteArrayElements.?(self.env, self.array, @ptrCast(@constCast(self.bytes.ptr)), c.JNI_ABORT);
    }
};

fn create(
    env: *c.JNIEnv,
    _: c.jclass,
    det_fd: c.jint,
    det_offset: c.jlong,
    det_size: c.jlong,
    det_spec: c.jbyteArray,
    rec_fd: c.jint,
    rec_offset: c.jlong,
    rec_size: c.jlong,
    rec_spec: c.jbyteArray,
    dictionary: c.jbyteArray,
    detector_accelerator: c.jint,
) callconv(.c) c.jlong {
    const ds = ByteArray.get(env, det_spec);
    defer ds.release();
    const rs = ByteArray.get(env, rec_spec);
    defer rs.release();
    const dict = ByteArray.get(env, dictionary);
    defer dict.release();
    const s = engine.Session.create(
        gpa,
        .{ .fd = det_fd, .offset = @intCast(det_offset), .size = @intCast(det_size) },
        ds.bytes,
        .{ .fd = rec_fd, .offset = @intCast(rec_offset), .size = @intCast(rec_size) },
        rs.bytes,
        dict.bytes,
        if (detector_accelerator == 2) .gpu else .cpu,
        .{ .threads = performanceCores() },
    ) catch |err| {
        throw(env, .load, err);
        return 0;
    };
    return @bitCast(@intFromPtr(s));
}

// Estimate a thread count from peak frequencies. Android schedules the workers.
fn performanceCores() u32 {
    var max_khz: [64]u32 = undefined;
    var count: usize = 0;
    while (count < max_khz.len) : (count += 1) {
        var path: [64]u8 = undefined;
        const name = std.fmt.bufPrintSentinel(&path, "/sys/devices/system/cpu/cpu{d}/cpufreq/cpuinfo_max_freq", .{count}, 0) catch unreachable;
        const fd = std.c.open(name, .{ .ACCMODE = .RDONLY });
        if (fd < 0) break;
        defer _ = std.c.close(fd);
        var text: [16]u8 = undefined;
        const n = std.c.read(fd, &text, text.len);
        if (n <= 0) break;
        max_khz[count] = std.fmt.parseInt(u32, std.mem.trim(u8, text[0..@intCast(n)], " \n"), 10) catch break;
    }
    if (count == 0) return 4;
    const slowest = std.mem.min(u32, max_khz[0..count]);
    var fast: u32 = 0;
    for (max_khz[0..count]) |khz| fast += @intFromBool(khz > slowest);
    return std.math.clamp(if (fast == 0) @as(u32, @intCast(count)) else fast, 1, 4);
}

fn recognizeYuv(
    env: *c.JNIEnv,
    _: c.jclass,
    handle: c.jlong,
    y: c.jobject,
    u: c.jobject,
    v: c.jobject,
    y_stride: c.jint,
    uv_stride: c.jint,
    uv_pixel_stride: c.jint,
    width: c.jint,
    height: c.jint,
    crop_left: c.jint,
    crop_top: c.jint,
    crop_width: c.jint,
    crop_height: c.jint,
    quarter_turns: c.jint,
    mirror: c.jboolean,
    mode: c.jint,
) callconv(.c) c.jobject {
    if (crop_left < 0 or crop_top < 0 or crop_width <= 0 or crop_height <= 0 or
        crop_left >= width or crop_top >= height or crop_width > width - crop_left or crop_height > height - crop_top)
    {
        throw(env, .recognize, error.InvalidCrop);
        return null;
    }
    const address = jni(env).GetDirectBufferAddress.?;
    const img: engine.image.Image = .{ .yuv420 = .{
        .y = @ptrCast(address(env, y)),
        .u = @ptrCast(address(env, u)),
        .v = @ptrCast(address(env, v)),
        .y_stride = @intCast(y_stride),
        .uv_stride = @intCast(uv_stride),
        .uv_pixel_stride = @intCast(uv_pixel_stride),
        .width = @intCast(width),
        .height = @intCast(height),
    } };
    const view: engine.image.View = .{
        .image = img,
        .crop = .{ .x = @intCast(crop_left), .y = @intCast(crop_top), .width = @intCast(crop_width), .height = @intCast(crop_height) },
        .quarter_turns = @intCast(quarter_turns & 3),
        .mirror = mirror != 0,
    };
    return finish(env, run(handle, view, mode));
}

fn recognizeBitmap(
    env: *c.JNIEnv,
    _: c.jclass,
    handle: c.jlong,
    bitmap: c.jobject,
    quarter_turns: c.jint,
    mirror: c.jboolean,
    mode: c.jint,
) callconv(.c) c.jobject {
    var info: c.AndroidBitmapInfo = undefined;
    if (c.AndroidBitmap_getInfo(env, bitmap, &info) != c.ANDROID_BITMAP_RESULT_SUCCESS or
        info.format != c.ANDROID_BITMAP_FORMAT_RGBA_8888)
    {
        throw(env, .recognize, error.UnsupportedBitmap);
        return null;
    }
    var pixels: ?*anyopaque = null;
    if (c.AndroidBitmap_lockPixels(env, bitmap, &pixels) != c.ANDROID_BITMAP_RESULT_SUCCESS) {
        throw(env, .recognize, error.BitmapLockFailed);
        return null;
    }
    var view = engine.image.View.whole(.{ .rgba = .{
        .pixels = @ptrCast(pixels.?),
        .stride = info.stride,
        .width = info.width,
        .height = info.height,
    } });
    view.quarter_turns = @intCast(quarter_turns & 3);
    view.mirror = mirror != 0;
    const bytes = run(handle, view, mode);
    // Unlocking is a JNI call, which is not allowed while an exception is pending.
    _ = c.AndroidBitmap_unlockPixels(env, bitmap);
    return finish(env, bytes);
}

fn run(handle: c.jlong, view: engine.image.View, mode: c.jint) anyerror![]const u8 {
    return session(handle).recognize(view, @fromBackingInt(@intCast(mode)));
}

fn finish(env: *c.JNIEnv, bytes: anyerror![]const u8) c.jobject {
    const b = bytes catch |err| {
        throw(env, .recognize, err);
        return null;
    };
    return jni(env).NewDirectByteBuffer.?(env, @ptrCast(@constCast(b.ptr)), @intCast(b.len));
}

fn setCancelled(_: *c.JNIEnv, _: c.jclass, handle: c.jlong, cancelled: c.jboolean) callconv(.c) void {
    session(handle).cancelled.store(cancelled != 0, .release);
}

fn trim(_: *c.JNIEnv, _: c.jclass, handle: c.jlong) callconv(.c) void {
    session(handle).trim();
}

fn detectorAccelerator(_: *c.JNIEnv, _: c.jclass, handle: c.jlong) callconv(.c) c.jint {
    return @backingInt(session(handle).detector.accelerator);
}

fn destroy(_: *c.JNIEnv, _: c.jclass, handle: c.jlong) callconv(.c) void {
    session(handle).destroy();
}

fn method(comptime name: [:0]const u8, comptime signature: [:0]const u8, comptime f: anytype) c.JNINativeMethod {
    return .{ .name = @constCast(name.ptr), .signature = @constCast(signature.ptr), .fnPtr = @ptrCast(@constCast(&f)) };
}

const methods = [_]c.JNINativeMethod{
    method("create", "(IJJ[BIJJ[B[BI)J", create),
    method("recognizeYuv", "(JLjava/nio/ByteBuffer;Ljava/nio/ByteBuffer;Ljava/nio/ByteBuffer;IIIIIIIIIIZI)Ljava/nio/ByteBuffer;", recognizeYuv),
    method("recognizeBitmap", "(JLandroid/graphics/Bitmap;IZI)Ljava/nio/ByteBuffer;", recognizeBitmap),
    method("setCancelled", "(JZ)V", setCancelled),
    method("trim", "(J)V", trim),
    method("detectorAccelerator", "(J)I", detectorAccelerator),
    method("destroy", "(J)V", destroy),
};

export fn JNI_OnLoad(vm: *c.JavaVM, _: ?*anyopaque) c.jint {
    var env_ptr: ?*anyopaque = null;
    if (vm.*.*.GetEnv.?(vm, &env_ptr, c.JNI_VERSION_1_6) != c.JNI_OK) return c.JNI_ERR;
    const env: *c.JNIEnv = @ptrCast(@alignCast(env_ptr.?));
    const f = jni(env);
    const native = f.FindClass.?(env, native_class) orelse return c.JNI_ERR;
    if (f.RegisterNatives.?(env, native, &methods, methods.len) != c.JNI_OK) return c.JNI_ERR;
    const local = f.FindClass.?(env, exception_class) orelse return c.JNI_ERR;
    exception = f.NewGlobalRef.?(env, local);
    exception_init = f.GetMethodID.?(env, exception, "<init>", "(ILjava/lang/String;)V") orelse return c.JNI_ERR;
    return c.JNI_VERSION_1_6;
}
