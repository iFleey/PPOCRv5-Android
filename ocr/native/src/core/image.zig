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
const geometry = @import("geometry.zig");
const Matrix = geometry.Matrix;

/// Android RGBA_8888 byte order.
pub const Rgba = struct { pixels: [*]const u8, stride: usize, width: u32, height: u32 };

/// CameraX YUV_420_888 planes with half-resolution chroma.
pub const Yuv420 = struct {
    y: [*]const u8,
    u: [*]const u8,
    v: [*]const u8,
    y_stride: usize,
    uv_stride: usize,
    uv_pixel_stride: usize,
    width: u32,
    height: u32,
};

pub const Image = union(enum) {
    rgba: Rgba,
    yuv420: Yuv420,

    pub fn width(self: Image) u32 {
        return switch (self) {
            inline else => |i| i.width,
        };
    }

    pub fn height(self: Image) u32 {
        return switch (self) {
            inline else => |i| i.height,
        };
    }
};

pub const Rect = struct { x: u32, y: u32, width: u32, height: u32 };

/// Crop first, rotate clockwise, then mirror. Result coordinates use this view.
pub const View = struct {
    image: Image,
    crop: Rect,
    quarter_turns: u2 = 0,
    mirror: bool = false,

    pub fn whole(image: Image) View {
        return .{ .image = image, .crop = .{ .x = 0, .y = 0, .width = image.width(), .height = image.height() } };
    }

    pub fn width(self: View) u32 {
        return if (self.quarter_turns % 2 == 0) self.crop.width else self.crop.height;
    }

    pub fn height(self: View) u32 {
        return if (self.quarter_turns % 2 == 0) self.crop.height else self.crop.width;
    }

    pub fn toSource(self: View) Matrix {
        const cw: f32 = @floatFromInt(self.crop.width);
        const ch: f32 = @floatFromInt(self.crop.height);
        const unmirror = if (self.mirror)
            Matrix.affine(-1, 0, @floatFromInt(self.width()), 0, 1, 0)
        else
            Matrix.identity;
        const unrotate = switch (self.quarter_turns) {
            0 => Matrix.identity,
            1 => Matrix.affine(0, 1, 0, -1, 0, ch),
            2 => Matrix.affine(-1, 0, cw, 0, -1, ch),
            3 => Matrix.affine(0, -1, cw, 1, 0, 0),
        };
        const offset = Matrix.scaleTranslate(1, 1, @floatFromInt(self.crop.x), @floatFromInt(self.crop.y));
        return offset.compose(unrotate.compose(unmirror));
    }
};

/// Per-channel normalization `(x / 255 - mean) / std`, channels in BGR order like PaddleOCR.
pub const Normalization = struct {
    mean: [3]f32,
    std: [3]f32,
};

/// Sample in source coordinates so odd crop origins preserve the chroma phase.
pub fn sample(view: View, to_view: Matrix, width: usize, height: usize, norm: Normalization, out: []f32) void {
    std.debug.assert(out.len >= width * height * 3);
    var scale: [3]f32 = undefined;
    var bias: [3]f32 = undefined;
    for (0..3) |c| {
        scale[c] = 1 / (255 * norm.std[c]);
        bias[c] = -norm.mean[c] / norm.std[c];
    }
    const to_source = view.toSource().compose(to_view);
    const crop = view.crop;
    const left: f32 = @floatFromInt(crop.x);
    const top: f32 = @floatFromInt(crop.y);
    const right: f32 = @floatFromInt(crop.x + crop.width);
    const bottom: f32 = @floatFromInt(crop.y + crop.height);
    var o: usize = 0;
    for (0..height) |ty| {
        const fy: f32 = @as(f32, @floatFromInt(ty)) + 0.5;
        for (0..width) |tx| {
            const p = to_source.apply(@as(f32, @floatFromInt(tx)) + 0.5, fy);
            var bgr: [3]f32 = .{ 0, 0, 0 };
            if (p.x >= left and p.y >= top and p.x < right and p.y < bottom) {
                const t = taps(p.x - 0.5, p.y - 0.5, crop);
                bgr = switch (view.image) {
                    .rgba => |i| bilinearRgba(i, t),
                    .yuv420 => |i| bilinearYuv(i, t),
                };
            }
            for (0..3) |c| out[o + c] = bgr[c] * scale[c] + bias[c];
            o += 3;
        }
    }
}

const Taps = struct { x0: usize, x1: usize, y0: usize, y1: usize, wx: f32, wy: f32 };

fn taps(x: f32, y: f32, crop: Rect) Taps {
    const last_x = crop.x + crop.width - 1;
    const last_y = crop.y + crop.height - 1;
    const cx = std.math.clamp(x, @as(f32, @floatFromInt(crop.x)), @as(f32, @floatFromInt(last_x)));
    const cy = std.math.clamp(y, @as(f32, @floatFromInt(crop.y)), @as(f32, @floatFromInt(last_y)));
    const x0: usize = @intFromFloat(cx);
    const y0: usize = @intFromFloat(cy);
    return .{
        .x0 = x0,
        .y0 = y0,
        .x1 = @min(x0 + 1, last_x),
        .y1 = @min(y0 + 1, last_y),
        .wx = cx - @as(f32, @floatFromInt(x0)),
        .wy = cy - @as(f32, @floatFromInt(y0)),
    };
}

fn lerp2(a: f32, b: f32, c: f32, d: f32, t: Taps) f32 {
    const top = a + (b - a) * t.wx;
    const bottom = c + (d - c) * t.wx;
    return top + (bottom - top) * t.wy;
}

fn bilinearRgba(i: Rgba, t: Taps) [3]f32 {
    const r0 = i.pixels + t.y0 * i.stride;
    const r1 = i.pixels + t.y1 * i.stride;
    var out: [3]f32 = undefined;
    for (0..3) |c| {
        const s = 2 - c;
        out[c] = lerp2(
            @floatFromInt(r0[t.x0 * 4 + s]),
            @floatFromInt(r0[t.x1 * 4 + s]),
            @floatFromInt(r1[t.x0 * 4 + s]),
            @floatFromInt(r1[t.x1 * 4 + s]),
            t,
        );
    }
    return out;
}

fn bilinearYuv(i: Yuv420, t: Taps) [3]f32 {
    const luma = lerp2(
        @floatFromInt(i.y[t.y0 * i.y_stride + t.x0]),
        @floatFromInt(i.y[t.y0 * i.y_stride + t.x1]),
        @floatFromInt(i.y[t.y1 * i.y_stride + t.x0]),
        @floatFromInt(i.y[t.y1 * i.y_stride + t.x1]),
        t,
    );
    // Chroma is read at the nearest subsampled position; text edges live in luma.
    const cx: usize = @intFromFloat(@round(@as(f32, @floatFromInt(t.x0)) + t.wx) / 2);
    const cy: usize = @intFromFloat(@round(@as(f32, @floatFromInt(t.y0)) + t.wy) / 2);
    const ci = cy * i.uv_stride + cx * i.uv_pixel_stride;
    const u = @as(f32, @floatFromInt(i.u[ci])) - 128;
    const v = @as(f32, @floatFromInt(i.v[ci])) - 128;
    // Full-range BT.601, the camera's JFIF convention.
    return .{
        std.math.clamp(luma + 1.772 * u, 0, 255),
        std.math.clamp(luma - 0.344136 * u - 0.714136 * v, 0, 255),
        std.math.clamp(luma + 1.402 * v, 0, 255),
    };
}

test "view orientation maps corners" {
    const pixels: [4 * 6 * 4]u8 = @splat(0);
    const img: Image = .{ .rgba = .{ .pixels = &pixels, .stride = 16, .width = 4, .height = 6 } };
    var view = View.whole(img);
    view.quarter_turns = 1;
    try std.testing.expectEqual(@as(u32, 6), view.width());
    // After a clockwise quarter turn the view's top-left shows the source's bottom-left.
    const p = view.toSource().apply(0, 0);
    try std.testing.expectApproxEqAbs(@as(f32, 0), p.x, 1e-6);
    try std.testing.expectApproxEqAbs(@as(f32, 6), p.y, 1e-6);
    view.mirror = true;
    const q = view.toSource().apply(0, 0);
    try std.testing.expectApproxEqAbs(@as(f32, 0), q.x, 1e-6);
    try std.testing.expectApproxEqAbs(@as(f32, 0), q.y, 1e-6);
}

test "sample normalizes BGR" {
    const pixels = [_]u8{ 255, 0, 0, 255 };
    const img: Image = .{ .rgba = .{ .pixels = &pixels, .stride = 4, .width = 1, .height = 1 } };
    var out: [3]f32 = undefined;
    sample(View.whole(img), Matrix.identity, 1, 1, .{ .mean = .{ 0.5, 0.5, 0.5 }, .std = .{ 0.5, 0.5, 0.5 } }, &out);
    try std.testing.expectEqualSlices(f32, &.{ -1, -1, 1 }, &out);
}

test "rotated crops use black padding and interpolate only within the viewport" {
    var y: [80]u8 = @splat(235);
    for (1..7) |row| @memset(y[row * 10 + 1 ..][0..4], 80);
    const uv: [16]u8 = @splat(128);
    var view: View = .{
        .image = .{ .yuv420 = .{
            .y = &y,
            .u = &uv,
            .v = &uv,
            .y_stride = 10,
            .uv_stride = 4,
            .uv_pixel_stride = 1,
            .width = 8,
            .height = 8,
        } },
        .crop = .{ .x = 1, .y = 1, .width = 4, .height = 6 },
    };
    const norm: Normalization = .{ .mean = @splat(0.5), .std = @splat(0.5) };
    for (0..8) |i| {
        view.quarter_turns = @intCast(i % 4);
        view.mirror = i >= 4;
        var out: [12 * 12 * 3]f32 = undefined;
        sample(view, Matrix.scaleTranslate(0.5, 0.5, 0, 0), 12, 12, norm, &out);
        for (0..144) |p| {
            const inside = p % 12 < 2 * view.width() and p / 12 < 2 * view.height();
            const expected: f32 = if (inside) 160.0 / 255.0 - 1 else -1;
            try std.testing.expectApproxEqAbs(expected, out[p * 3], 1e-6);
        }
    }
}

test "odd YUV crop keeps the source chroma grid and UV pixel stride" {
    const y: [8]u8 = @splat(100);
    const uv = [_]u8{ 128, 128, 148, 128 };
    const view: View = .{
        .image = .{ .yuv420 = .{
            .y = &y,
            .u = &uv,
            .v = uv[1..].ptr,
            .y_stride = 4,
            .uv_stride = 4,
            .uv_pixel_stride = 2,
            .width = 4,
            .height = 2,
        } },
        .crop = .{ .x = 1, .y = 0, .width = 2, .height = 2 },
    };
    var out: [6]f32 = undefined;
    sample(view, Matrix.identity, 2, 1, .{ .mean = @splat(0), .std = @splat(1) }, &out);
    try std.testing.expectApproxEqAbs(@as(f32, 100.0 / 255.0), out[0], 1e-6);
    try std.testing.expectApproxEqAbs(@as(f32, 135.44 / 255.0), out[3], 1e-6);
}
