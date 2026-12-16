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
const Quad = geometry.Quad;

const min_width = 16;
pub const segment_overlap = 96;

pub const LinePlan = struct {
    width: u32,
    to_view: Matrix,
};

/// Plans the crop of `quad` at `height` pixels, keeping its aspect ratio. Boxes at least 1.5
/// times taller than wide are read as vertical text, turned a quarter counter-clockwise.
pub fn planLine(quad: Quad, height: u32) LinePlan {
    const size = geometry.quadSize(quad);
    const vertical = size.height >= 1.5 * size.width;
    const along = if (vertical) size.height else size.width;
    const across = @max(if (vertical) size.width else size.height, 1);
    const h: f32 = @floatFromInt(height);
    const width: u32 = @max(min_width, @as(u32, @intFromFloat(@ceil(h * along / across))));
    const w: f32 = @floatFromInt(width);
    const corners: Quad = if (vertical) .{ quad[1], quad[2], quad[3], quad[0] } else quad;
    return .{ .width = width, .to_view = geometry.rectToQuad(w, h, corners) };
}

/// Maps CTC classes to text: class 0 is blank, classes 1..n are dictionary entries, and the
/// last class is a space when the model appends one.
pub const Dictionary = struct {
    entries: []const []const u8,
    append_space: bool,

    pub fn classes(self: Dictionary) usize {
        return self.entries.len + 1 + @intFromBool(self.append_space);
    }

    pub fn text(self: Dictionary, class: u32) []const u8 {
        return if (class <= self.entries.len) self.entries[class - 1] else " ";
    }

    /// Splits newline-separated entries; `out` must hold one slice per line.
    pub fn parse(bytes: []const u8, append_space: bool, out: [][]const u8) !Dictionary {
        var it = std.mem.splitScalar(u8, std.mem.trimEnd(u8, bytes, "\n"), '\n');
        var n: usize = 0;
        while (it.next()) |line| : (n += 1) {
            if (n == out.len) return error.DictionaryTooLong;
            out[n] = std.mem.trimEnd(u8, line, "\r");
        }
        if (n != out.len) return error.DictionaryTooShort;
        return .{ .entries = out, .append_space = append_space };
    }

    pub fn countEntries(bytes: []const u8) usize {
        return std.mem.count(u8, std.mem.trimEnd(u8, bytes, "\n"), "\n") + 1;
    }
};

pub const Char = struct {
    class: u32,
    prob: f32,
    /// Horizontal extent in the line crop, in crop pixels.
    begin: f32,
    end: f32,

    fn centre(self: Char) f32 {
        return (self.begin + self.end) / 2;
    }

    fn samePeak(a: Char, b: Char, step: f32) bool {
        // Allow sub-step drift, but preserve the blank step between repeated symbols.
        return a.class == b.class and @max(a.begin, b.begin) - @min(a.end, b.end) < step / 2;
    }
};

/// Append decoded characters in crop pixels, offset by x_offset for segmented lines.
pub fn decode(
    gpa: std.mem.Allocator,
    probs: []const f32,
    steps: usize,
    classes: usize,
    width: f32,
    x_offset: f32,
    out: *std.ArrayList(Char),
) !void {
    const step_width = width / @as(f32, @floatFromInt(steps));
    const first = out.items.len;
    var previous: u32 = 0;
    for (0..steps) |t| {
        const row = probs[t * classes ..][0..classes];
        const best = argmax(row);
        const x = x_offset + @as(f32, @floatFromInt(t)) * step_width;
        if (best != 0 and best == previous) {
            const last = &out.items[out.items.len - 1];
            last.prob = @max(last.prob, row[best]);
            last.end = x + step_width;
        } else if (best != 0) {
            try out.append(gpa, .{ .class = best, .prob = row[best], .begin = x, .end = x + step_width });
        }
        previous = best;
    }
    if (x_offset > 0) joinSegments(out, first, x_offset + segment_overlap / 2, step_width);
}

fn joinSegments(out: *std.ArrayList(Char), first: usize, seam: f32, step: f32) void {
    const chars = out.items;
    var left = first;
    while (left > 0 and chars[left - 1].centre() >= seam) left -= 1;
    var right = first;
    while (right < chars.len and chars[right].centre() < seam) right += 1;

    if (left < first and right > first and chars[left].samePeak(chars[right - 1], step)) {
        left += 1;
    } else if (left > 0 and right < chars.len and chars[left - 1].samePeak(chars[right], step)) {
        right += 1;
    }
    const tail = chars[right..];
    std.mem.copyForwards(Char, chars[left..][0..tail.len], tail);
    out.shrinkRetainingCapacity(left + tail.len);
}

fn argmax(row: []const f32) u32 {
    const lanes = 16;
    const V = @Vector(lanes, f32);
    var best_v: V = @splat(-std.math.inf(f32));
    var i: usize = 0;
    while (i + lanes <= row.len) : (i += lanes) best_v = @max(best_v, @as(V, row[i..][0..lanes].*));
    var best = @reduce(.Max, best_v);
    while (i < row.len) : (i += 1) best = @max(best, row[i]);
    return @intCast(std.mem.indexOfScalar(f32, row, best).?);
}

pub fn confidence(chars: []const Char) f32 {
    if (chars.len == 0) return 0;
    var sum: f32 = 0;
    for (chars) |c| sum += c.prob;
    return sum / @as(f32, @floatFromInt(chars.len));
}

/// Preserve ASCII runs when reversing right-to-left text.
pub fn reverseRightToLeft(dict: Dictionary, chars: []Char) void {
    std.mem.reverse(Char, chars);
    var i: usize = 0;
    while (i < chars.len) {
        if (!keepsOrder(dict.text(chars[i].class))) {
            i += 1;
            continue;
        }
        var j = i;
        while (j < chars.len and keepsOrder(dict.text(chars[j].class))) j += 1;
        std.mem.reverse(Char, chars[i..j]);
        i = j;
    }
}

fn keepsOrder(text: []const u8) bool {
    if (text.len != 1) return false;
    return std.ascii.isAlphanumeric(text[0]) or std.mem.indexOfScalar(u8, " :*./%+-", text[0]) != null;
}

test "planLine keeps aspect and turns vertical boxes" {
    const horizontal: Quad = .{ .{ .x = 0, .y = 0 }, .{ .x = 100, .y = 0 }, .{ .x = 100, .y = 20 }, .{ .x = 0, .y = 20 } };
    const h = planLine(horizontal, 48);
    try std.testing.expectEqual(@as(u32, 240), h.width);
    const p = h.to_view.apply(240, 48);
    try std.testing.expectApproxEqAbs(@as(f32, 100), p.x, 1e-3);

    const vertical: Quad = .{ .{ .x = 0, .y = 0 }, .{ .x = 20, .y = 0 }, .{ .x = 20, .y = 100 }, .{ .x = 0, .y = 100 } };
    const v = planLine(vertical, 48);
    try std.testing.expectEqual(@as(u32, 240), v.width);
    // The crop's top-left is the box's top-right: the column is read top to bottom.
    const start = v.to_view.apply(0, 0);
    try std.testing.expectApproxEqAbs(@as(f32, 20), start.x, 1e-3);
    try std.testing.expectApproxEqAbs(@as(f32, 0), start.y, 1e-3);
}

test "a shifted CTC peak survives the seam once, adjacent repeated digits survive twice" {
    const a: Char = .{ .class = 5, .prob = 1, .begin = 6256, .end = 6264 };
    const b: Char = .{ .class = 5, .prob = 1, .begin = 6247.97, .end = 6263.96 };
    const c: Char = .{ .class = 5, .prob = 1, .begin = 6247.68, .end = 6255.61 };
    var storage: [2]Char = undefined;
    var chars = std.ArrayList(Char).initBuffer(&storage);
    for ([_][2]Char{ .{ a, b }, .{ b, a }, .{ a, c }, .{ c, a } }) |pair| {
        storage = pair;
        chars.items.len = 2;
        joinSegments(&chars, 1, 6256, 8);
        try std.testing.expectEqual(1, chars.items.len);
    }
    storage[0] = .{ .class = 5, .prob = 1, .begin = 6240, .end = 6248 };
    storage[1] = a;
    chars.items.len = 2;
    joinSegments(&chars, 1, 6256, 8);
    try std.testing.expectEqual(2, chars.items.len);
}

test "decode merges repeats and drops blanks" {
    const gpa = std.testing.allocator;
    // Classes: blank, "a", "b", space.
    const probs = [_]f32{
        0.1, 0.8, 0.05, 0.05,
        0.1, 0.9, 0.0,  0.0,
        0.9, 0.1, 0.0,  0.0,
        0.1, 0.7, 0.1,  0.1,
        0.0, 0.0, 0.2,  0.8,
    };
    var chars: std.ArrayList(Char) = .empty;
    defer chars.deinit(gpa);
    try decode(gpa, &probs, 5, 4, 40, 0, &chars);
    try std.testing.expectEqual(@as(usize, 3), chars.items.len);
    try std.testing.expectEqual(@as(u32, 1), chars.items[0].class);
    try std.testing.expectEqual(@as(f32, 0.9), chars.items[0].prob);
    try std.testing.expectEqual(@as(f32, 16), chars.items[0].end);
    try std.testing.expectEqual(@as(u32, 3), chars.items[2].class);
}

test "right-to-left keeps Latin runs" {
    var entries = [_][]const u8{ "ا", "ب", "1", "2" };
    const dict: Dictionary = .{ .entries = &entries, .append_space = true };
    // Model output order: ا ب 1 2 → reading order: 12 ب ا
    var chars = [_]Char{
        .{ .class = 1, .prob = 1, .begin = 0, .end = 1 },
        .{ .class = 2, .prob = 1, .begin = 1, .end = 2 },
        .{ .class = 3, .prob = 1, .begin = 2, .end = 3 },
        .{ .class = 4, .prob = 1, .begin = 3, .end = 4 },
    };
    reverseRightToLeft(dict, &chars);
    const got = [_]u32{ chars[0].class, chars[1].class, chars[2].class, chars[3].class };
    try std.testing.expectEqualSlices(u32, &.{ 3, 4, 2, 1 }, &got);
}
