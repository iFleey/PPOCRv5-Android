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

pub const Point = struct {
    x: f32,
    y: f32,

    fn sub(a: Point, b: Point) Point {
        return .{ .x = a.x - b.x, .y = a.y - b.y };
    }

    fn distance(a: Point, b: Point) f32 {
        return std.math.hypot(a.x - b.x, a.y - b.y);
    }
};

/// Clockwise from the top-left of the text.
pub const Quad = [4]Point;

/// Row-major homogeneous transform. An affine transform has last row [0, 0, 1].
pub const Matrix = struct {
    m: [9]f32,

    pub const identity: Matrix = .{ .m = .{ 1, 0, 0, 0, 1, 0, 0, 0, 1 } };

    pub fn affine(a: f32, b: f32, c: f32, d: f32, e: f32, f: f32) Matrix {
        return .{ .m = .{ a, b, c, d, e, f, 0, 0, 1 } };
    }

    pub fn scaleTranslate(sx: f32, sy: f32, tx: f32, ty: f32) Matrix {
        return affine(sx, 0, tx, 0, sy, ty);
    }

    pub fn apply(self: Matrix, x: f32, y: f32) Point {
        const m = self.m;
        const w = m[6] * x + m[7] * y + m[8];
        return .{ .x = (m[0] * x + m[1] * y + m[2]) / w, .y = (m[3] * x + m[4] * y + m[5]) / w };
    }

    /// The transform that applies `inner` first, then `outer`.
    pub fn compose(outer: Matrix, inner: Matrix) Matrix {
        var r: [9]f32 = undefined;
        for (0..3) |i| for (0..3) |j| {
            r[i * 3 + j] = outer.m[i * 3] * inner.m[j] + outer.m[i * 3 + 1] * inner.m[3 + j] + outer.m[i * 3 + 2] * inner.m[6 + j];
        };
        return .{ .m = r };
    }

    pub fn inverse(self: Matrix) Matrix {
        var a: [9]f64 = undefined;
        for (&a, self.m) |*d, s| d.* = s;
        const c00 = a[4] * a[8] - a[5] * a[7];
        const c01 = a[5] * a[6] - a[3] * a[8];
        const c02 = a[3] * a[7] - a[4] * a[6];
        const inv_det = 1 / (a[0] * c00 + a[1] * c01 + a[2] * c02);
        const r = [9]f64{
            c00, a[2] * a[7] - a[1] * a[8], a[1] * a[5] - a[2] * a[4],
            c01, a[0] * a[8] - a[2] * a[6], a[2] * a[3] - a[0] * a[5],
            c02, a[1] * a[6] - a[0] * a[7], a[0] * a[4] - a[1] * a[3],
        };
        var out: Matrix = undefined;
        for (&out.m, r) |*d, s| d.* = @floatCast(s * inv_det);
        return out;
    }
};

/// The projective map taking the rectangle [0, w] × [0, h] onto `q`, corner to corner
/// (Heckbert's closed form for the unit square, then a scale).
pub fn rectToQuad(w: f32, h: f32, q: Quad) Matrix {
    const x0 = q[0].x;
    const y0 = q[0].y;
    const x1 = q[1].x;
    const y1 = q[1].y;
    const x2 = q[2].x;
    const y2 = q[2].y;
    const x3 = q[3].x;
    const y3 = q[3].y;
    const sx = x0 - x1 + x2 - x3;
    const sy = y0 - y1 + y2 - y3;
    var g: f32 = 0;
    var k: f32 = 0;
    if (sx != 0 or sy != 0) {
        const dx1 = x1 - x2;
        const dx2 = x3 - x2;
        const dy1 = y1 - y2;
        const dy2 = y3 - y2;
        const den = dx1 * dy2 - dx2 * dy1;
        g = (sx * dy2 - dx2 * sy) / den;
        k = (dx1 * sy - sx * dy1) / den;
    }
    const unit: Matrix = .{ .m = .{
        x1 - x0 + g * x1, x3 - x0 + k * x3, x0,
        y1 - y0 + g * y1, y3 - y0 + k * y3, y0,
        g,                k,                1,
    } };
    return unit.compose(Matrix.scaleTranslate(1 / w, 1 / h, 0, 0));
}

pub fn transformQuad(m: Matrix, q: Quad) Quad {
    var out: Quad = undefined;
    for (&out, q) |*d, p| d.* = m.apply(p.x, p.y);
    return out;
}

/// Width as the longer of the top and bottom edges, height as the longer of the side edges.
pub fn quadSize(q: Quad) struct { width: f32, height: f32 } {
    return .{
        .width = @max(q[0].distance(q[1]), q[3].distance(q[2])),
        .height = @max(q[0].distance(q[3]), q[1].distance(q[2])),
    };
}

pub const Bounds = struct { x0: f32, y0: f32, x1: f32, y1: f32 };

pub fn quadBounds(q: Quad) Bounds {
    var b: Bounds = .{ .x0 = q[0].x, .y0 = q[0].y, .x1 = q[0].x, .y1 = q[0].y };
    for (q[1..]) |p| {
        b.x0 = @min(b.x0, p.x);
        b.y0 = @min(b.y0, p.y);
        b.x1 = @max(b.x1, p.x);
        b.y1 = @max(b.y1, p.y);
    }
    return b;
}

pub const MinAreaRect = struct {
    quad: Quad,
    width: f32,
    height: f32,

    pub fn shortSide(self: MinAreaRect) f32 {
        return @min(self.width, self.height);
    }

    pub fn grow(self: MinAreaRect, d: f32) MinAreaRect {
        const c = Point{
            .x = (self.quad[0].x + self.quad[2].x) / 2,
            .y = (self.quad[0].y + self.quad[2].y) / 2,
        };
        var out = self;
        for (&out.quad, self.quad) |*o, p| {
            const v = p.sub(c);
            const ex = self.quad[1].sub(self.quad[0]);
            const ey = self.quad[3].sub(self.quad[0]);
            const lx = @max(std.math.hypot(ex.x, ex.y), 1e-6);
            const ly = @max(std.math.hypot(ey.x, ey.y), 1e-6);
            const sx: f32 = if (v.x * ex.x + v.y * ex.y >= 0) 1 else -1;
            const sy: f32 = if (v.x * ey.x + v.y * ey.y >= 0) 1 else -1;
            o.* = .{
                .x = p.x + d * (sx * ex.x / lx + sy * ey.x / ly),
                .y = p.y + d * (sx * ex.y / lx + sy * ey.y / ly),
            };
        }
        out.width += 2 * d;
        out.height += 2 * d;
        return out;
    }
};

/// The minimum-area enclosing rectangle of `points`, with corners ordered like PaddleOCR's
/// `get_mini_boxes`. `points` is reordered in place; `hull` must hold `points.len + 1` items.
pub fn minAreaRect(points: []Point, hull: []Point) MinAreaRect {
    const h = convexHull(points, hull);
    if (h.len < 3) return rectFromCorners(boundingCorners(h));

    var best_area = std.math.inf(f32);
    var best: [4]Point = undefined;
    for (h, 0..) |p, i| {
        const e = h[(i + 1) % h.len].sub(p);
        const len = std.math.hypot(e.x, e.y);
        if (len == 0) continue;
        const u = Point{ .x = e.x / len, .y = e.y / len };
        var min_u = std.math.inf(f32);
        var max_u = -std.math.inf(f32);
        var min_n = std.math.inf(f32);
        var max_n = -std.math.inf(f32);
        for (h) |q| {
            const d = q.sub(p);
            const pu = d.x * u.x + d.y * u.y;
            const pn = -d.x * u.y + d.y * u.x;
            min_u = @min(min_u, pu);
            max_u = @max(max_u, pu);
            min_n = @min(min_n, pn);
            max_n = @max(max_n, pn);
        }
        const area = (max_u - min_u) * (max_n - min_n);
        if (area < best_area) {
            best_area = area;
            const corner = struct {
                fn at(o: Point, dir: Point, a: f32, b: f32) Point {
                    return .{ .x = o.x + a * dir.x - b * dir.y, .y = o.y + a * dir.y + b * dir.x };
                }
            }.at;
            best = .{
                corner(p, u, min_u, min_n), corner(p, u, max_u, min_n),
                corner(p, u, max_u, max_n), corner(p, u, min_u, max_n),
            };
        }
    }
    return rectFromCorners(best);
}

fn boundingCorners(points: []const Point) [4]Point {
    var x0: f32 = points[0].x;
    var y0: f32 = points[0].y;
    var x1 = x0;
    var y1 = y0;
    for (points[1..]) |p| {
        x0 = @min(x0, p.x);
        y0 = @min(y0, p.y);
        x1 = @max(x1, p.x);
        y1 = @max(y1, p.y);
    }
    return .{ .{ .x = x0, .y = y0 }, .{ .x = x1, .y = y0 }, .{ .x = x1, .y = y1 }, .{ .x = x0, .y = y1 } };
}

fn rectFromCorners(corners: [4]Point) MinAreaRect {
    // PaddleOCR orders the box by x, then takes the upper point of each pair as the top edge.
    var p = corners;
    std.mem.sort(Point, &p, {}, struct {
        fn lt(_: void, a: Point, b: Point) bool {
            return a.x < b.x or (a.x == b.x and a.y < b.y);
        }
    }.lt);
    const tl, const bl = if (p[1].y > p[0].y) .{ p[0], p[1] } else .{ p[1], p[0] };
    const tr, const br = if (p[3].y > p[2].y) .{ p[2], p[3] } else .{ p[3], p[2] };
    return .{
        .quad = .{ tl, tr, br, bl },
        .width = corners[0].distance(corners[1]),
        .height = corners[1].distance(corners[2]),
    };
}

/// Andrew's monotone chain. Returns the hull counter-clockwise in image coordinates.
fn convexHull(points: []Point, out: []Point) []Point {
    std.mem.sort(Point, points, {}, struct {
        fn lt(_: void, a: Point, b: Point) bool {
            return a.x < b.x or (a.x == b.x and a.y < b.y);
        }
    }.lt);
    if (points.len < 3) {
        @memcpy(out[0..points.len], points);
        return out[0..points.len];
    }
    const cross = struct {
        fn f(o: Point, a: Point, b: Point) f32 {
            return (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x);
        }
    }.f;
    var n: usize = 0;
    for (points) |p| {
        while (n >= 2 and cross(out[n - 2], out[n - 1], p) <= 0) n -= 1;
        out[n] = p;
        n += 1;
    }
    const lower = n + 1;
    var i = points.len - 1;
    while (i > 0) {
        i -= 1;
        const p = points[i];
        while (n >= lower and cross(out[n - 2], out[n - 1], p) <= 0) n -= 1;
        out[n] = p;
        n += 1;
    }
    return out[0 .. n - 1];
}

/// Two lines share a row if their tops differ by less than half the shorter height.
pub fn sortReadingOrder(comptime T: type, items: []T, comptime quadOf: fn (T) Quad) void {
    std.mem.sort(T, items, {}, struct {
        fn lt(_: void, a: T, b: T) bool {
            const qa = quadOf(a)[0];
            const qb = quadOf(b)[0];
            return qa.y < qb.y or (qa.y == qb.y and qa.x < qb.x);
        }
    }.lt);
    var changed = true;
    while (changed) {
        changed = false;
        if (items.len < 2) break;
        for (0..items.len - 1) |i| {
            const a = quadOf(items[i]);
            const b = quadOf(items[i + 1]);
            const row = 0.5 * @min(quadSize(a).height, quadSize(b).height);
            if (@abs(b[0].y - a[0].y) < row and b[0].x < a[0].x) {
                std.mem.swap(T, &items[i], &items[i + 1]);
                changed = true;
            }
        }
    }
}

test "rectToQuad maps corners" {
    const q: Quad = .{ .{ .x = 10, .y = 20 }, .{ .x = 110, .y = 25 }, .{ .x = 108, .y = 60 }, .{ .x = 12, .y = 55 } };
    const m = rectToQuad(200, 48, q);
    const corners = [_][2]f32{ .{ 0, 0 }, .{ 200, 0 }, .{ 200, 48 }, .{ 0, 48 } };
    for (corners, q) |c, want| {
        const got = m.apply(c[0], c[1]);
        try std.testing.expectApproxEqAbs(want.x, got.x, 1e-3);
        try std.testing.expectApproxEqAbs(want.y, got.y, 1e-3);
    }
    const back = m.inverse().apply(q[2].x, q[2].y);
    try std.testing.expectApproxEqAbs(@as(f32, 200), back.x, 1e-2);
    try std.testing.expectApproxEqAbs(@as(f32, 48), back.y, 1e-2);
}

test "minAreaRect of a rotated rectangle" {
    // Rectangle 40 × 10 rotated by 30 degrees, sampled at its corners and edge midpoints.
    const angle: f32 = std.math.pi / 6.0;
    const u = Point{ .x = @cos(angle), .y = @sin(angle) };
    var pts: [8]Point = undefined;
    const coords = [_][2]f32{ .{ 0, 0 }, .{ 40, 0 }, .{ 40, 10 }, .{ 0, 10 }, .{ 20, 0 }, .{ 40, 5 }, .{ 20, 10 }, .{ 0, 5 } };
    for (&pts, coords) |*p, c| p.* = .{ .x = 100 + c[0] * u.x - c[1] * u.y, .y = 50 + c[0] * u.y + c[1] * u.x };
    var hull: [9]Point = undefined;
    const r = minAreaRect(&pts, &hull);
    try std.testing.expectApproxEqAbs(@as(f32, 400), r.width * r.height, 1e-2);
    try std.testing.expectApproxEqAbs(@as(f32, 10), r.shortSide(), 1e-3);
    const g = r.grow(2);
    try std.testing.expectApproxEqAbs(@as(f32, 14), g.shortSide(), 1e-3);
    const s = quadSize(g.quad);
    try std.testing.expectApproxEqAbs(@as(f32, 14 * 44), s.width * s.height, 1e-1);
}

test "reading order swaps lines on the same row" {
    const L = struct {
        q: Quad,
        fn quad(l: @This()) Quad {
            return l.q;
        }
    };
    const box = struct {
        fn at(x: f32, y: f32) L {
            return .{ .q = .{ .{ .x = x, .y = y }, .{ .x = x + 50, .y = y }, .{ .x = x + 50, .y = y + 20 }, .{ .x = x, .y = y + 20 } } };
        }
    }.at;
    var lines = [_]L{ box(100, 52), box(0, 55), box(0, 0) };
    sortReadingOrder(L, &lines, L.quad);
    try std.testing.expectEqual(@as(f32, 0), lines[0].q[0].y);
    try std.testing.expectEqual(@as(f32, 0), lines[1].q[0].x);
    try std.testing.expectEqual(@as(f32, 100), lines[2].q[0].x);
}
