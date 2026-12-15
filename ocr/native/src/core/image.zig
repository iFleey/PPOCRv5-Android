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

    fn factors(self: Normalization) struct { [3]f32, [3]f32 } {
        var scale: [3]f32 = undefined;
        var bias: [3]f32 = undefined;
        for (0..3) |c| {
            scale[c] = 1 / (255 * self.std[c]);
            bias[c] = -self.mean[c] / self.std[c];
        }
        return .{ scale, bias };
    }
};

/// Sample in source coordinates so odd crop origins preserve the chroma phase.
pub fn sample(view: View, to_view: Matrix, width: usize, height: usize, norm: Normalization, out: []f32) void {
    std.debug.assert(out.len >= width * height * 3);
    const scale, const bias = norm.factors();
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
                const x = axis(p.x, crop.x, crop.width);
                const y = axis(p.y, crop.y, crop.height);
                bgr = switch (view.image) {
                    .rgba => |i| bilinearRgba(i, x, y),
                    .yuv420 => |i| bilinearYuv(i, x, y),
                };
            }
            for (0..3) |c| out[o + c] = bgr[c] * scale[c] + bias[c];
            o += 3;
        }
    }
}

pub const Axis = struct {
    lo: u32,
    hi: u32,
    weight: f32,

    fn chroma(self: Axis) usize {
        return (self.lo + @as(u32, @intFromBool(self.weight >= 0.5))) / 2;
    }
};

fn axis(p: f32, start: u32, length: u32) Axis {
    const last = start + length - 1;
    const x = std.math.clamp(p - 0.5, @as(f32, @floatFromInt(start)), @as(f32, @floatFromInt(last)));
    const lo: u32 = @intFromFloat(x);
    return .{ .lo = lo, .hi = @min(lo + 1, last), .weight = x - @as(f32, @floatFromInt(lo)) };
}

/// Detector tiles stay axis-aligned after rotation. Returns false for empty or uniform RGBA tiles.
pub fn sampleTile(view: View, to_view: Matrix, columns: []Axis, rows: []Axis, norm: Normalization, out: []f32) bool {
    const m = view.toSource().compose(to_view).m;
    const crop = view.crop;
    const swapped = view.quarter_turns % 2 != 0;
    const xs = if (swapped) fillAxis(rows, m[1], m[2], crop.x, crop.width) else fillAxis(columns, m[0], m[2], crop.x, crop.width);
    const ys = if (swapped) fillAxis(columns, m[3], m[5], crop.y, crop.height) else fillAxis(rows, m[4], m[5], crop.y, crop.height);
    if (xs.len == 0 or ys.len == 0) return false;
    if (view.image == .rgba and solid(view.image.rgba, xs, ys)) return false;
    const scale, const bias = norm.factors();
    const pixels = std.mem.bytesAsSlice([3]f32, std.mem.sliceAsBytes(out));
    switch (view.image) {
        inline else => |src| {
            const read = if (@TypeOf(src) == Rgba) bilinearRgba else bilinearYuv;
            const horizontal = if (swapped) ys else xs;
            const vertical = if (swapped) xs else ys;
            for (vertical, 0..) |v, y| {
                const row = pixels[y * columns.len ..][0..columns.len];
                for (horizontal, row[0..horizontal.len]) |h, *pixel| {
                    const bgr = if (swapped) read(src, v, h) else read(src, h, v);
                    for (0..3) |c| pixel[c] = bgr[c] * scale[c] + bias[c];
                }
                @memset(row[horizontal.len..], bias);
            }
            @memset(pixels[vertical.len * columns.len ..], bias);
        },
    }
    return true;
}

fn solid(src: Rgba, xs: []const Axis, ys: []const Axis) bool {
    const left = @min(xs[0].lo, xs[xs.len - 1].lo);
    const right = @max(xs[0].hi, xs[xs.len - 1].hi);
    const top = @min(ys[0].lo, ys[ys.len - 1].lo);
    const bottom = @max(ys[0].hi, ys[ys.len - 1].hi);
    const start = src.pixels + top * src.stride + 4 * left;
    for (0..bottom - top + 1) |y| {
        const row = (start + y * src.stride)[0 .. 4 * (right - left + 1)];
        if (!std.mem.eql(u8, row[0..4], start[0..4]) or !std.mem.eql(u8, row[4..], row[0 .. row.len - 4])) return false;
    }
    return true;
}

fn fillAxis(buffer: []Axis, step: f32, offset: f32, start: u32, length: u32) []const Axis {
    const first: f32 = @floatFromInt(start);
    const end: f32 = @floatFromInt(start + length);
    for (buffer, 0..) |*a, i| {
        const p = step * (@as(f32, @floatFromInt(i)) + 0.5) + offset;
        if (p < first or p >= end) return buffer[0..i];
        a.* = axis(p, start, length);
    }
    return buffer;
}

fn lerp2(a: f32, b: f32, c: f32, d: f32, wx: f32, wy: f32) f32 {
    const top = a + (b - a) * wx;
    const bottom = c + (d - c) * wx;
    return top + (bottom - top) * wy;
}

fn bilinearRgba(i: Rgba, x: Axis, y: Axis) [3]f32 {
    const r0 = i.pixels + y.lo * i.stride;
    const r1 = i.pixels + y.hi * i.stride;
    var out: [3]f32 = undefined;
    for (0..3) |c| {
        const s = 2 - c;
        out[c] = lerp2(
            @floatFromInt(r0[x.lo * 4 + s]),
            @floatFromInt(r0[x.hi * 4 + s]),
            @floatFromInt(r1[x.lo * 4 + s]),
            @floatFromInt(r1[x.hi * 4 + s]),
            x.weight,
            y.weight,
        );
    }
    return out;
}

fn bilinearYuv(i: Yuv420, x: Axis, y: Axis) [3]f32 {
    const luma = lerp2(
        @floatFromInt(i.y[y.lo * i.y_stride + x.lo]),
        @floatFromInt(i.y[y.lo * i.y_stride + x.hi]),
        @floatFromInt(i.y[y.hi * i.y_stride + x.lo]),
        @floatFromInt(i.y[y.hi * i.y_stride + x.hi]),
        x.weight,
        y.weight,
    );
    const ci = y.chroma() * i.uv_stride + x.chroma() * i.uv_pixel_stride;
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

test "tile sampling matches the projective sampler at every rotation, mirror and padded edge" {
    var bytes: [12 * 9 * 4]u8 = undefined;
    for (&bytes, 0..) |*b, i| b.* = @truncate(i * 37);
    const images = [_]Image{
        .{ .rgba = .{ .pixels = &bytes, .width = 11, .height = 9, .stride = 48 } },
        .{ .yuv420 = .{
            .y = &bytes,
            .u = bytes[108..].ptr,
            .v = bytes[109..].ptr,
            .width = 11,
            .height = 9,
            .y_stride = 12,
            .uv_stride = 12,
            .uv_pixel_stride = 2,
        } },
    };
    var cols: [17]Axis = undefined;
    var rows: [13]Axis = undefined;
    var expected: [17 * 13 * 3]f32 = undefined;
    var actual: [17 * 13 * 3]f32 = undefined;
    const norm: Normalization = .{ .mean = .{ 0.45, 0.5, 0.48 }, .std = @splat(0.2) };
    for (images) |img| {
        for (0..8) |i| {
            const view: View = .{ .image = img, .crop = .{ .x = 1, .y = 1, .width = 9, .height = 7 }, .quarter_turns = @intCast(i % 4), .mirror = i >= 4 };
            for ([_]Matrix{ Matrix.identity, Matrix.scaleTranslate(0.63, 0.63, 1.26, 2.52), Matrix.scaleTranslate(1.8, 1.8, 0, 0) }) |m| {
                sample(view, m, cols.len, rows.len, norm, &expected);
                try std.testing.expect(sampleTile(view, m, &cols, &rows, norm, &actual));
                try std.testing.expectEqualSlices(f32, &expected, &actual);
            }
        }
    }
}

test "only a uniform tile can be skipped, including its last interpolation tap" {
    var pixels: [8 * 6 * 4]u8 = @splat(255);
    const img: Image = .{ .rgba = .{ .pixels = &pixels, .stride = 32, .width = 8, .height = 6 } };
    var view = View.whole(img);
    var cols: [9]Axis = undefined;
    var rows: [9]Axis = undefined;
    var out: [9 * 9 * 3]f32 = undefined;
    const norm: Normalization = .{ .mean = @splat(0), .std = @splat(1) };
    for (0..8) |i| {
        view.quarter_turns = @intCast(i % 4);
        view.mirror = i >= 4;
        pixels[pixels.len - 2] = 255;
        try std.testing.expect(!sampleTile(view, Matrix.identity, &cols, &rows, norm, &out));
        pixels[pixels.len - 2] = 254;
        try std.testing.expect(sampleTile(view, Matrix.identity, &cols, &rows, norm, &out));
    }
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
    try std.testing.expectEqual(0, axis(1.99, 1, 3).chroma());
    try std.testing.expectEqual(1, axis(2.00, 1, 3).chroma());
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
