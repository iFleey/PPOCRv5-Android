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
const Point = geometry.Point;
const Quad = geometry.Quad;

pub const Params = struct {
    thresh: f32,
    box_thresh: f32,
    /// Expansion of each box, as a multiple of its area over its perimeter.
    unclip_ratio: f32,
    /// Only the first max_candidates components proceed to box fitting.
    max_candidates: u32,
};

const min_size = 3;

pub const Box = struct {
    quad: Quad,
    score: f32,
    tile: u32 = 0,
};

pub const Workspace = struct {
    runs: std.ArrayList(Run) = .empty,
    parent: std.ArrayList(u32) = .empty,
    component: std.ArrayList(u32) = .empty,
    offsets: std.ArrayList(u32) = .empty,
    points: std.ArrayList(Point) = .empty,
    hull: std.ArrayList(Point) = .empty,

    pub fn deinit(self: *Workspace, gpa: std.mem.Allocator) void {
        self.runs.deinit(gpa);
        self.parent.deinit(gpa);
        self.component.deinit(gpa);
        self.offsets.deinit(gpa);
        self.points.deinit(gpa);
        self.hull.deinit(gpa);
    }
};

const Run = struct { y: u32, x0: u32, x1: u32 };

/// Appends the boxes found in `prob` (row-major, `width` × `height`) to `out`, in map
/// coordinates. Returns true if `max_candidates` cut the search short.
pub fn findBoxes(
    gpa: std.mem.Allocator,
    ws: *Workspace,
    prob: []const f32,
    width: u32,
    height: u32,
    params: Params,
    out: *std.ArrayList(Box),
) !bool {
    try labelRuns(gpa, ws, prob, width, height, params.thresh);
    const runs = ws.runs.items;
    const roots = ws.parent.items;

    try ws.component.resize(gpa, runs.len);
    @memset(ws.component.items, std.math.maxInt(u32));
    ws.offsets.clearRetainingCapacity();
    try ws.offsets.append(gpa, 0);
    var count: u32 = 0;
    for (runs, 0..) |_, i| {
        const r = find(roots, @intCast(i));
        if (ws.component.items[r] == std.math.maxInt(u32)) {
            ws.component.items[r] = count;
            count += 1;
            if (count <= params.max_candidates) try ws.offsets.append(gpa, 0);
        }
        const c = ws.component.items[r];
        if (c < params.max_candidates) ws.offsets.items[c + 1] += 1;
    }
    const truncated = count > params.max_candidates;
    const kept = @min(count, params.max_candidates);

    // The run endpoints suffice for the convex hull.
    var total: u32 = 0;
    // Each write cursor finishes at the start of the next component.
    const cursor = ws.offsets.items[1..];
    for (cursor) |*o| {
        const n = o.*;
        o.* = total;
        total += 2 * n;
    }
    try ws.points.resize(gpa, total);
    for (runs, 0..) |run, i| {
        const c = ws.component.items[find(roots, @intCast(i))];
        if (c >= kept) continue;
        const y: f32 = @floatFromInt(run.y);
        ws.points.items[cursor[c]] = .{ .x = @floatFromInt(run.x0), .y = y };
        ws.points.items[cursor[c] + 1] = .{ .x = @floatFromInt(run.x1), .y = y };
        cursor[c] += 2;
    }

    for (0..kept) |c| {
        const pts = ws.points.items[ws.offsets.items[c]..ws.offsets.items[c + 1]];
        try ws.hull.resize(gpa, pts.len + 1);
        const rect = geometry.minAreaRect(pts, ws.hull.items);
        if (rect.shortSide() < min_size) continue;
        const score = boxScore(prob, width, height, rect.quad);
        if (score < params.box_thresh) continue;
        const area = rect.width * rect.height;
        const perimeter = 2 * (rect.width + rect.height);
        const grown = rect.grow(area * params.unclip_ratio / perimeter);
        if (grown.shortSide() < min_size + 2) continue;
        try out.append(gpa, .{ .quad = grown.quad, .score = score });
    }
    return truncated;
}

/// Finds horizontal runs above `thresh` and joins 8-connected runs of adjacent rows.
fn labelRuns(gpa: std.mem.Allocator, ws: *Workspace, prob: []const f32, width: u32, height: u32, thresh: f32) !void {
    ws.runs.clearRetainingCapacity();
    ws.parent.clearRetainingCapacity();
    var prev_start: usize = 0;
    var prev_end: usize = 0;
    for (0..height) |y| {
        const row = prob[y * width ..][0..width];
        const start = ws.runs.items.len;
        // Runs of both rows are sorted by x, so a cursor skips previous runs left of the new one.
        var scan = prev_start;
        var x: u32 = 0;
        while (x < width) {
            while (x < width and !(row[x] > thresh)) x += 1;
            if (x == width) break;
            const x0 = x;
            while (x < width and row[x] > thresh) x += 1;
            const id: u32 = @intCast(ws.runs.items.len);
            try ws.runs.append(gpa, .{ .y = @intCast(y), .x0 = x0, .x1 = x - 1 });
            try ws.parent.append(gpa, id);
            while (scan < prev_end and ws.runs.items[scan].x1 + 1 < x0) scan += 1;
            var j = scan;
            while (j < prev_end and ws.runs.items[j].x0 <= x) : (j += 1) union_(ws.parent.items, id, @intCast(j));
        }
        prev_start = start;
        prev_end = ws.runs.items.len;
    }
}

fn find(parent: []u32, i: u32) u32 {
    var r = i;
    while (parent[r] != r) r = parent[r];
    var j = i;
    while (parent[j] != r) {
        const next = parent[j];
        parent[j] = r;
        j = next;
    }
    return r;
}

fn union_(parent: []u32, a: u32, b: u32) void {
    const ra = find(parent, a);
    const rb = find(parent, b);
    if (ra != rb) parent[@max(ra, rb)] = @min(ra, rb);
}

fn boxScore(prob: []const f32, width: u32, height: u32, q: Quad) f32 {
    const b = geometry.quadBounds(q);
    const x0: u32 = @intFromFloat(std.math.clamp(@floor(b.x0), 0, @as(f32, @floatFromInt(width - 1))));
    const x1: u32 = @intFromFloat(std.math.clamp(@ceil(b.x1), 0, @as(f32, @floatFromInt(width - 1))));
    const y0: u32 = @intFromFloat(std.math.clamp(@floor(b.y0), 0, @as(f32, @floatFromInt(height - 1))));
    const y1: u32 = @intFromFloat(std.math.clamp(@ceil(b.y1), 0, @as(f32, @floatFromInt(height - 1))));
    var sum: f64 = 0;
    var n: u64 = 0;
    var y = y0;
    while (y <= y1) : (y += 1) {
        const span = scanline(q, @floatFromInt(y)) orelse continue;
        const a: u32 = @intFromFloat(std.math.clamp(@round(span[0]), @as(f32, @floatFromInt(x0)), @as(f32, @floatFromInt(x1))));
        const e: u32 = @intFromFloat(std.math.clamp(@round(span[1]), @as(f32, @floatFromInt(x0)), @as(f32, @floatFromInt(x1))));
        for (prob[y * width + a .. y * width + e + 1]) |p| sum += p;
        n += e - a + 1;
    }
    return if (n == 0) 0 else @floatCast(sum / @as(f64, @floatFromInt(n)));
}

/// The x extent where the horizontal line at `y` crosses the convex quad, if it does.
fn scanline(q: Quad, y: f32) ?[2]f32 {
    var lo = std.math.inf(f32);
    var hi = -std.math.inf(f32);
    for (0..4) |i| {
        const a = q[i];
        const b = q[(i + 1) % 4];
        if ((y < @min(a.y, b.y)) or (y > @max(a.y, b.y))) continue;
        if (a.y == b.y) {
            lo = @min(lo, @min(a.x, b.x));
            hi = @max(hi, @max(a.x, b.x));
        } else {
            const x = a.x + (y - a.y) * (b.x - a.x) / (b.y - a.y);
            lo = @min(lo, x);
            hi = @max(hi, x);
        }
    }
    return if (lo <= hi) .{ lo, hi } else null;
}

pub fn mergeAcrossTiles(boxes: *std.ArrayList(Box)) void {
    var i: usize = 0;
    while (i < boxes.items.len) : (i += 1) {
        var j = i + 1;
        while (j < boxes.items.len) {
            if (boxes.items[i].tile != boxes.items[j].tile and sameLine(boxes.items[i].quad, boxes.items[j].quad)) {
                var pts: [8]Point = boxes.items[i].quad ++ boxes.items[j].quad;
                var hull: [9]Point = undefined;
                boxes.items[i].quad = geometry.minAreaRect(&pts, &hull).quad;
                boxes.items[i].score = @max(boxes.items[i].score, boxes.items[j].score);
                _ = boxes.swapRemove(j);
                j = i + 1;
            } else j += 1;
        }
    }
}

fn sameLine(a: Quad, b: Quad) bool {
    const ba = geometry.quadBounds(a);
    const bb = geometry.quadBounds(b);
    if (ba.x1 < bb.x0 or bb.x1 < ba.x0) return false;
    const overlap = @min(ba.y1, bb.y1) - @max(ba.y0, bb.y0);
    return overlap >= 0.5 * @min(ba.y1 - ba.y0, bb.y1 - bb.y0);
}

/// Tile (c, r) starts at (c * step_x, r * step_y) in detector pixels.
pub const Tiling = struct {
    scale: f32,
    columns: u32,
    rows: u32,
    step_x: u32,
    step_y: u32,

    pub fn count(self: Tiling) u32 {
        return self.columns * self.rows;
    }

    pub fn tileToView(self: Tiling, index: u32) geometry.Matrix {
        const ox: f32 = @floatFromInt((index % self.columns) * self.step_x);
        const oy: f32 = @floatFromInt((index / self.columns) * self.step_y);
        const inv = 1 / self.scale;
        return geometry.Matrix.scaleTranslate(inv, inv, ox * inv, oy * inv);
    }
};

pub fn tileToFit(view_width: u32, view_height: u32, tile_width: u32, tile_height: u32) Tiling {
    const sx = @as(f32, @floatFromInt(tile_width)) / @as(f32, @floatFromInt(view_width));
    const sy = @as(f32, @floatFromInt(tile_height)) / @as(f32, @floatFromInt(view_height));
    return .{ .scale = @min(sx, sy), .columns = 1, .rows = 1, .step_x = tile_width, .step_y = tile_height };
}

pub fn tileForPage(view_width: u32, view_height: u32, tile_width: u32, tile_height: u32) Tiling {
    const w: f32 = @floatFromInt(view_width);
    const h: f32 = @floatFromInt(view_height);
    var scale = @max(1, 736 / @min(w, h));
    scale = @min(scale, 4000 / @max(w, h));
    const overlap_x = tile_width / 5;
    const overlap_y = tile_height / 5;
    const step_x = tile_width - overlap_x;
    const step_y = tile_height - overlap_y;
    const span = struct {
        fn tiles(extent: f32, tile: u32, overlap: u32, step: u32) u32 {
            const e: u32 = @intFromFloat(@ceil(extent));
            return if (e <= tile) 1 else (e - overlap + step - 1) / step;
        }
    }.tiles;
    return .{
        .scale = scale,
        .columns = span(w * scale, tile_width, overlap_x, step_x),
        .rows = span(h * scale, tile_height, overlap_y, step_y),
        .step_x = step_x,
        .step_y = step_y,
    };
}

test "each box keeps its tile when another row merges" {
    const box = struct {
        fn make(tile: u32, x: f32, y: f32) Box {
            return .{ .tile = tile, .score = 1, .quad = .{
                .{ .x = x, .y = y },            .{ .x = x + 100, .y = y },
                .{ .x = x + 100, .y = y + 20 }, .{ .x = x, .y = y + 20 },
            } };
        }
    }.make;
    var storage = [_]Box{ box(0, 500, 10), box(1, 520, 10), box(1, 970, 60), box(2, 1030, 60) };
    var boxes = std.ArrayList(Box).initBuffer(&storage);
    boxes.items.len = storage.len;
    mergeAcrossTiles(&boxes);
    try std.testing.expectEqual(2, boxes.items.len);
    try std.testing.expectApproxEqAbs(@as(f32, 160), geometry.quadSize(boxes.items[1].quad).width, 0.01);

    storage = .{ box(0, 500, 10), box(1, 520, 10), box(2, 1040, 60), box(2, 1130, 60) };
    boxes.items.len = storage.len;
    mergeAcrossTiles(&boxes);
    try std.testing.expectEqual(3, boxes.items.len);
}

test "page tiling covers the scaled view" {
    const t = tileForPage(1080, 2400, 640, 640);
    try std.testing.expectEqual(@as(f32, 1), t.scale);
    try std.testing.expectEqual(@as(u32, 2), t.columns);
    try std.testing.expect((t.rows - 1) * t.step_y + 640 >= 2400);
    const last = t.tileToView(t.count() - 1).apply(640, 640);
    try std.testing.expect(last.x >= 1080 and last.y >= 2400);
    const small = tileForPage(300, 100, 640, 640);
    try std.testing.expectApproxEqAbs(@as(f32, 7.36), small.scale, 1e-4);
}

test "findBoxes finds a filled rectangle" {
    const gpa = std.testing.allocator;
    const w = 64;
    const h = 32;
    var prob: [w * h]f32 = @splat(0);
    for (10..20) |y| for (8..50) |x| {
        prob[y * w + x] = 0.9;
    };
    var ws: Workspace = .{};
    defer ws.deinit(gpa);
    var boxes: std.ArrayList(Box) = .empty;
    defer boxes.deinit(gpa);
    const truncated = try findBoxes(gpa, &ws, &prob, w, h, .{ .thresh = 0.3, .box_thresh = 0.6, .unclip_ratio = 1.5, .max_candidates = 10 }, &boxes);
    try std.testing.expect(!truncated);
    try std.testing.expectEqual(@as(usize, 1), boxes.items.len);
    const b = boxes.items[0];
    try std.testing.expect(b.score > 0.85);
    // The 41 by 9 rectangle grows by 41 * 9 * 1.5 / (2 * 50) pixels on each side.
    const s = geometry.quadSize(b.quad);
    try std.testing.expectApproxEqAbs(@as(f32, 41 + 11.07), s.width, 0.1);
    try std.testing.expectApproxEqAbs(@as(f32, 9 + 11.07), s.height, 0.1);
    try std.testing.expect(b.quad[0].x < b.quad[1].x and b.quad[0].y < b.quad[3].y);
}

test "findBoxes drops thin and faint regions" {
    const gpa = std.testing.allocator;
    const w = 32;
    var prob: [w * w]f32 = @splat(0);
    for (2..30) |x| prob[5 * w + x] = 0.9; // one pixel tall
    for (10..20) |y| for (5..25) |x| {
        prob[y * w + x] = 0.35; // above thresh, below box_thresh
    };
    var ws: Workspace = .{};
    defer ws.deinit(gpa);
    var boxes: std.ArrayList(Box) = .empty;
    defer boxes.deinit(gpa);
    _ = try findBoxes(gpa, &ws, &prob, w, w, .{ .thresh = 0.3, .box_thresh = 0.6, .unclip_ratio = 1.5, .max_candidates = 10 }, &boxes);
    try std.testing.expectEqual(@as(usize, 0), boxes.items.len);
}

test "component limit keeps the first boxes and does not materialize discarded points" {
    const gpa = std.testing.allocator;
    var ws: Workspace = .{};
    defer ws.deinit(gpa);
    var boxes: std.ArrayList(Box) = .empty;
    defer boxes.deinit(gpa);
    var prob: [48 * 16]f32 = @splat(0);
    for (2..12) |y| {
        for (0..3) |c| @memset(prob[y * 48 + c * 16 + 2 ..][0..10], 0.9);
    }
    for ([_]u32{ 0, 2, 3 }) |limit| {
        boxes.clearRetainingCapacity();
        const partial = try findBoxes(gpa, &ws, &prob, 48, 16, .{ .thresh = 0.3, .box_thresh = 0.6, .unclip_ratio = 1.5, .max_candidates = limit }, &boxes);
        try std.testing.expectEqual(limit < 3, partial);
        try std.testing.expectEqual(limit, boxes.items.len);
        try std.testing.expectEqual(limit * 20, ws.points.items.len);
        for (boxes.items, 0..) |box, i| try std.testing.expectApproxEqAbs(@as(f32, @floatFromInt(16 * i)) - 1.375, box.quad[0].x, 0.01);
    }
}
