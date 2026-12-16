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

//! Handwritten bindings for the LiteRT 2.4 C ABI.

const std = @import("std");

const Status = c_int;
const ParamIndex = usize;
const EnvironmentHandle = *opaque {};
const ModelHandle = *opaque {};
const OptionsHandle = *opaque {};
const OpaqueOptionsHandle = *opaque {};
const CompiledModelHandle = *opaque {};
const TensorBufferHandle = *opaque {};
const RequirementsHandle = *opaque {};

pub const max_rank = 8;

/// `LiteRtLayout`: a 7-bit rank and a has-strides bit share the first word.
pub const Layout = extern struct {
    bits: u32 = 0,
    dimensions: [max_rank]i32 = @splat(0),
    strides: [max_rank]u32 = @splat(0),

    pub fn init(shape: []const i32) Layout {
        var l: Layout = .{ .bits = @intCast(shape.len) };
        @memcpy(l.dimensions[0..shape.len], shape);
        return l;
    }

    pub fn dims(self: *const Layout) []const i32 {
        return self.dimensions[0 .. self.bits & 0x7f];
    }

    pub fn elementCount(self: *const Layout) usize {
        var n: usize = 1;
        for (self.dims()) |d| n *= @intCast(d);
        return n;
    }
};

const RankedTensorType = extern struct {
    element_type: c_int,
    layout: Layout,
};

comptime {
    std.debug.assert(@sizeOf(Layout) == 68);
    std.debug.assert(@sizeOf(RankedTensorType) == 72);
}

const element_float32 = 1;
const lock_read = 0;
const lock_write = 1;

pub const host_alignment = 64;

extern fn LiteRtCreateEnvironment(num_options: c_int, options: ?*const anyopaque, env: *EnvironmentHandle) Status;
extern fn LiteRtDestroyEnvironment(env: EnvironmentHandle) void;
extern fn LiteRtCreateModelFromFd(env: EnvironmentHandle, fd: c_int, offset: usize, size: usize, model: *ModelHandle) Status;
extern fn LiteRtDestroyModel(model: ModelHandle) void;
extern fn LiteRtCreateOptions(options: *OptionsHandle) Status;
extern fn LiteRtDestroyOptions(options: OptionsHandle) void;
extern fn LiteRtCreateOpaqueOptions(identifier: [*:0]const u8, payload: ?*anyopaque, destructor: *const fn (?*anyopaque) callconv(.c) void, options: *OpaqueOptionsHandle) Status;
extern fn LiteRtDestroyOpaqueOptions(options: OpaqueOptionsHandle) void;
extern fn LiteRtAddOpaqueOptions(options: OptionsHandle, opaque_options: OpaqueOptionsHandle) Status;
extern fn LiteRtSetOptionsHardwareAccelerators(options: OptionsHandle, accelerators: c_int) Status;
extern fn LiteRtCreateCompiledModel(env: EnvironmentHandle, model: ModelHandle, options: OptionsHandle, compiled: *CompiledModelHandle) Status;
extern fn LiteRtDestroyCompiledModel(compiled: CompiledModelHandle) void;
extern fn LiteRtCompiledModelIsNonCpuFullyAccelerated(compiled: CompiledModelHandle, fully: *bool) Status;
extern fn LiteRtGetCompiledModelInputBufferRequirements(compiled: CompiledModelHandle, signature: ParamIndex, input: ParamIndex, requirements: *RequirementsHandle) Status;
extern fn LiteRtGetCompiledModelOutputBufferRequirements(compiled: CompiledModelHandle, signature: ParamIndex, output: ParamIndex, requirements: *RequirementsHandle) Status;
extern fn LiteRtGetCompiledModelInputTensorLayout(compiled: CompiledModelHandle, signature: ParamIndex, input: ParamIndex, layout: *Layout) Status;
extern fn LiteRtGetCompiledModelOutputTensorLayouts(compiled: CompiledModelHandle, signature: ParamIndex, count: usize, layouts: [*]Layout, update_allocation: bool) Status;
extern fn LiteRtCompiledModelResizeInputTensor(compiled: CompiledModelHandle, signature: ParamIndex, input: ParamIndex, dims: [*]const c_int, count: usize) Status;
extern fn LiteRtRunCompiledModel(compiled: CompiledModelHandle, signature: ParamIndex, num_inputs: usize, inputs: [*]const TensorBufferHandle, num_outputs: usize, outputs: [*]const TensorBufferHandle) Status;
extern fn LiteRtSetCompiledModelCancellationFunction(compiled: CompiledModelHandle, data: ?*anyopaque, check: *const fn (?*anyopaque) callconv(.c) bool) Status;
extern fn LiteRtCreateManagedTensorBufferFromRequirements(env: EnvironmentHandle, tensor_type: *const RankedTensorType, requirements: RequirementsHandle, buffer: *TensorBufferHandle) Status;
extern fn LiteRtCreateTensorBufferFromHostMemory(tensor_type: *const RankedTensorType, address: *anyopaque, size: usize, deallocator: ?*const fn (*anyopaque) callconv(.c) void, buffer: *TensorBufferHandle) Status;
extern fn LiteRtDestroyTensorBuffer(buffer: TensorBufferHandle) void;
extern fn LiteRtLockTensorBuffer(buffer: TensorBufferHandle, address: *?*anyopaque, mode: c_int) Status;
extern fn LiteRtUnlockTensorBuffer(buffer: TensorBufferHandle) Status;

pub const Error = error{
    InvalidArgument,
    OutOfMemory,
    Unsupported,
    Cancelled,
    InvalidModel,
    CompilationFailed,
    RuntimeFailure,
};

fn check(status: Status) Error!void {
    return switch (status) {
        0 => {},
        1 => error.InvalidArgument,
        2 => error.OutOfMemory,
        5 => error.Unsupported,
        100 => error.Cancelled,
        500, 501 => error.InvalidModel,
        504 => error.CompilationFailed,
        else => error.RuntimeFailure,
    };
}

pub const Environment = struct {
    handle: EnvironmentHandle,

    pub fn create() Error!Environment {
        var h: EnvironmentHandle = undefined;
        try check(LiteRtCreateEnvironment(0, null, &h));
        return .{ .handle = h };
    }

    pub fn deinit(self: Environment) void {
        LiteRtDestroyEnvironment(self.handle);
    }
};

pub const Model = struct {
    handle: ModelHandle,

    /// Maps `size` bytes at `offset` of `fd`. LiteRT duplicates the descriptor, so the caller
    /// may close `fd` afterwards.
    pub fn fromFd(env: Environment, fd: c_int, offset: usize, size: usize) Error!Model {
        var h: ModelHandle = undefined;
        try check(LiteRtCreateModelFromFd(env.handle, fd, offset, size, &h));
        return .{ .handle = h };
    }

    pub fn deinit(self: Model) void {
        LiteRtDestroyModel(self.handle);
    }
};

pub const Accelerator = enum(c_int) {
    cpu = 1,
    gpu = 2,
};

pub const CpuOptions = struct {
    threads: u32 = 1,

    /// `TFLITE_XNNPACK_DELEGATE_FLAG_FORCE_FP16`.
    const flag_force_fp16: u32 = 0x4;

    // LiteRT parses the xnnpack payload as TOML in litert_cpu_options.cc.
    fn addTo(self: CpuOptions, options: OptionsHandle) Error!void {
        var text: [64]u8 = undefined;
        const fp16 = !@import("builtin").abi.isAndroid() or std.c.getauxval(std.elf.AT.HWCAP) & std.os.linux.HWCAP.ASIMDHP != 0;
        const flags: u32 = if (fp16) flag_force_fp16 else 0;
        const toml = std.fmt.bufPrintSentinel(&text, "num_threads = {d}\nflags = {d}\n", .{ self.threads, flags }, 0) catch unreachable;
        const payload: [*]u8 = @ptrCast(std.c.malloc(toml.len + 1) orelse return error.OutOfMemory);
        @memcpy(payload[0 .. toml.len + 1], toml[0 .. toml.len + 1]);
        var opaque_options: OpaqueOptionsHandle = undefined;
        check(LiteRtCreateOpaqueOptions("xnnpack", payload, freePayload, &opaque_options)) catch |err| {
            std.c.free(payload);
            return err;
        };
        check(LiteRtAddOpaqueOptions(options, opaque_options)) catch |err| {
            LiteRtDestroyOpaqueOptions(opaque_options);
            return err;
        };
    }

    fn freePayload(payload: ?*anyopaque) callconv(.c) void {
        std.c.free(payload);
    }
};

pub const CompiledModel = struct {
    handle: CompiledModelHandle,

    pub fn create(env: Environment, model: Model, accelerator: Accelerator, cpu: CpuOptions) Error!CompiledModel {
        var options: OptionsHandle = undefined;
        try check(LiteRtCreateOptions(&options));
        defer LiteRtDestroyOptions(options);
        try check(LiteRtSetOptionsHardwareAccelerators(options, @backingInt(accelerator)));
        try cpu.addTo(options);
        var h: CompiledModelHandle = undefined;
        try check(LiteRtCreateCompiledModel(env.handle, model.handle, options, &h));
        return .{ .handle = h };
    }

    pub fn deinit(self: CompiledModel) void {
        LiteRtDestroyCompiledModel(self.handle);
    }

    pub fn isNonCpuFullyAccelerated(self: CompiledModel) Error!bool {
        var fully = false;
        try check(LiteRtCompiledModelIsNonCpuFullyAccelerated(self.handle, &fully));
        return fully;
    }

    pub fn inputLayout(self: CompiledModel, index: usize) Error!Layout {
        var l: Layout = .{};
        try check(LiteRtGetCompiledModelInputTensorLayout(self.handle, 0, index, &l));
        return l;
    }

    /// The output layout; after resizing an input, pass `update` to recompute it.
    pub fn outputLayout(self: CompiledModel, update: bool) Error!Layout {
        var l: Layout = .{};
        try check(LiteRtGetCompiledModelOutputTensorLayouts(self.handle, 0, 1, @ptrCast(&l), update));
        return l;
    }

    pub fn resizeInput(self: CompiledModel, index: usize, dims: []const i32) Error!void {
        try check(LiteRtCompiledModelResizeInputTensor(self.handle, 0, index, dims.ptr, dims.len));
    }

    pub fn run(self: CompiledModel, inputs: []const TensorBuffer, outputs: []const TensorBuffer) Error!void {
        try check(LiteRtRunCompiledModel(self.handle, 0, inputs.len, @ptrCast(inputs.ptr), outputs.len, @ptrCast(outputs.ptr)));
    }

    pub fn setCancellation(self: CompiledModel, data: *anyopaque, isCancelled: *const fn (?*anyopaque) callconv(.c) bool) Error!void {
        try check(LiteRtSetCompiledModelCancellationFunction(self.handle, data, isCancelled));
    }
};

pub const TensorBuffer = extern struct {
    handle: TensorBufferHandle,

    pub fn forInput(env: Environment, compiled: CompiledModel, index: usize, layout: Layout) Error!TensorBuffer {
        var req: RequirementsHandle = undefined;
        try check(LiteRtGetCompiledModelInputBufferRequirements(compiled.handle, 0, index, &req));
        return managed(env, layout, req);
    }

    pub fn forOutput(env: Environment, compiled: CompiledModel, index: usize, layout: Layout) Error!TensorBuffer {
        var req: RequirementsHandle = undefined;
        try check(LiteRtGetCompiledModelOutputBufferRequirements(compiled.handle, 0, index, &req));
        return managed(env, layout, req);
    }

    fn managed(env: Environment, layout: Layout, req: RequirementsHandle) Error!TensorBuffer {
        const t: RankedTensorType = .{ .element_type = element_float32, .layout = layout };
        var h: TensorBufferHandle = undefined;
        try check(LiteRtCreateManagedTensorBufferFromRequirements(env.handle, &t, req, &h));
        return .{ .handle = h };
    }

    /// Wraps caller-owned memory, aligned to `host_alignment`, without copying.
    pub fn fromHost(layout: Layout, memory: []align(host_alignment) f32) Error!TensorBuffer {
        const t: RankedTensorType = .{ .element_type = element_float32, .layout = layout };
        var h: TensorBufferHandle = undefined;
        try check(LiteRtCreateTensorBufferFromHostMemory(&t, memory.ptr, memory.len * @sizeOf(f32), null, &h));
        return .{ .handle = h };
    }

    pub fn deinit(self: TensorBuffer) void {
        LiteRtDestroyTensorBuffer(self.handle);
    }

    pub fn lockForWrite(self: TensorBuffer, count: usize) Error![]f32 {
        return self.lock(count, lock_write);
    }

    pub fn lockForRead(self: TensorBuffer, count: usize) Error![]const f32 {
        return self.lock(count, lock_read);
    }

    fn lock(self: TensorBuffer, count: usize, mode: c_int) Error![]f32 {
        var address: ?*anyopaque = null;
        try check(LiteRtLockTensorBuffer(self.handle, &address, mode));
        const p: [*]f32 = @ptrCast(@alignCast(address.?));
        return p[0..count];
    }

    pub fn unlock(self: TensorBuffer) void {
        _ = LiteRtUnlockTensorBuffer(self.handle);
    }
};
