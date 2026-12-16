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

//! Little-endian wire format shared with internal/ResultParser.kt.

const std = @import("std");

pub const version = 1;

pub const Flags = packed struct(u32) {
    /// `max_candidates` cut detection short; some text may be missing.
    partial: bool = false,
    _: u31 = 0,
};

pub const Header = extern struct {
    version: u32 = version,
    flags: Flags = .{},
    view_width: u32,
    view_height: u32,
    line_count: u32,
    char_count: u32,
    lines_offset: u32,
    chars_offset: u32,
    text_offset: u32,
    text_size: u32,
    /// Hardware that ran each model: 1 CPU, 2 GPU.
    detector_accelerator: u32,
    recognizer_accelerator: u32,
    detect_ns: u64,
    recognize_ns: u64,
    total_ns: u64,
};

pub const Line = extern struct {
    /// Corners in view pixels, clockwise from top-left, as x, y pairs.
    quad: [8]f32,
    confidence: f32,
    detection_score: f32,
    text_offset: u32,
    text_size: u32,
    first_char: u32,
    char_count: u32,
};

pub const Char = extern struct {
    /// Extent along the line, as fractions of its length.
    begin: f32,
    end: f32,
    /// UTF-8 bytes within the line's text.
    text_offset: u32,
    text_size: u32,
};

comptime {
    std.debug.assert(@sizeOf(Header) == 72);
    std.debug.assert(@sizeOf(Line) == 56);
    std.debug.assert(@sizeOf(Char) == 16);
}

pub const Builder = struct {
    lines: std.ArrayList(Line) = .empty,
    chars: std.ArrayList(Char) = .empty,
    text: std.ArrayList(u8) = .empty,
    bytes: std.ArrayList(u8) = .empty,

    pub fn reset(self: *Builder) void {
        self.lines.clearRetainingCapacity();
        self.chars.clearRetainingCapacity();
        self.text.clearRetainingCapacity();
    }

    pub fn deinit(self: *Builder, gpa: std.mem.Allocator) void {
        self.lines.deinit(gpa);
        self.chars.deinit(gpa);
        self.text.deinit(gpa);
        self.bytes.deinit(gpa);
    }

    pub fn finish(self: *Builder, gpa: std.mem.Allocator, header: Header) ![]const u8 {
        var h = header;
        h.line_count = @intCast(self.lines.items.len);
        h.char_count = @intCast(self.chars.items.len);
        h.lines_offset = @sizeOf(Header);
        h.chars_offset = h.lines_offset + h.line_count * @sizeOf(Line);
        h.text_offset = h.chars_offset + h.char_count * @sizeOf(Char);
        h.text_size = @intCast(self.text.items.len);
        self.bytes.clearRetainingCapacity();
        try self.bytes.ensureTotalCapacity(gpa, h.text_offset + h.text_size);
        self.bytes.appendSliceAssumeCapacity(std.mem.asBytes(&h));
        self.bytes.appendSliceAssumeCapacity(std.mem.sliceAsBytes(self.lines.items));
        self.bytes.appendSliceAssumeCapacity(std.mem.sliceAsBytes(self.chars.items));
        self.bytes.appendSliceAssumeCapacity(self.text.items);
        return self.bytes.items;
    }
};
