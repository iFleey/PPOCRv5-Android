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

//! Kotlin reads the pack metadata. Only inference parameters are parsed here.

const std = @import("std");
const image = @import("image.zig");
const text_detection = @import("text_detection.zig");
const text_recognition = @import("text_recognition.zig");

pub const Kind = enum { det, rec };
pub const TextDirection = enum { ltr, rtl };

pub const DetectorSpec = struct {
    /// Fixed input size, height then width.
    size: [2]u32,
    normalization: image.Normalization,
    postprocess: text_detection.Params,
};

pub const RecognizerSpec = struct {
    height: u32,
    max_width: u32,
    normalization: image.Normalization,
    dictionary_entries: u32,
    append_space: bool,
    text_direction: TextDirection,
};

const Json = struct {
    schema: u32,
    kind: Kind,
    input: struct {
        size: ?[2]u32 = null,
        height: ?u32 = null,
        max_width: ?u32 = null,
        mean: [3]f32,
        std: [3]f32,
    },
    postprocess: ?struct {
        thresh: f32,
        box_thresh: f32,
        unclip_ratio: f32,
        max_candidates: u32,
    } = null,
    dictionary: ?struct { entries: u32, append_space: bool } = null,
    text_direction: TextDirection = .ltr,
};

fn parse(gpa: std.mem.Allocator, bytes: []const u8, kind: Kind) !Json {
    const parsed = try std.json.parseFromSlice(Json, gpa, bytes, .{ .ignore_unknown_fields = true });
    defer parsed.deinit();
    const j = parsed.value;
    if (j.schema != 1) return error.UnsupportedSchema;
    if (j.kind != kind) return error.WrongPackKind;
    return j;
}

pub fn parseDetector(gpa: std.mem.Allocator, bytes: []const u8) !DetectorSpec {
    const j = try parse(gpa, bytes, .det);
    return .{
        .size = j.input.size orelse return error.MissingField,
        .normalization = .{ .mean = j.input.mean, .std = j.input.std },
        .postprocess = .{
            .thresh = (j.postprocess orelse return error.MissingField).thresh,
            .box_thresh = j.postprocess.?.box_thresh,
            .unclip_ratio = j.postprocess.?.unclip_ratio,
            .max_candidates = j.postprocess.?.max_candidates,
        },
    };
}

pub fn parseRecognizer(gpa: std.mem.Allocator, bytes: []const u8) !RecognizerSpec {
    const j = try parse(gpa, bytes, .rec);
    const dictionary = j.dictionary orelse return error.MissingField;
    const max_width = j.input.max_width orelse return error.MissingField;
    if (max_width <= text_recognition.segment_overlap) return error.InvalidMaxWidth;
    return .{
        .height = j.input.height orelse return error.MissingField,
        .max_width = max_width,
        .normalization = .{ .mean = j.input.mean, .std = j.input.std },
        .dictionary_entries = dictionary.entries,
        .append_space = dictionary.append_space,
        .text_direction = j.text_direction,
    };
}

test "parse detector and recognizer specs" {
    const gpa = std.testing.allocator;
    const det = try parseDetector(gpa,
        \\{"schema": 1, "kind": "det", "id": "x", "name": "n",
        \\ "input": {"size": [640, 640], "mean": [0.485, 0.456, 0.406], "std": [0.229, 0.224, 0.225]},
        \\ "postprocess": {"box_thresh": 0.4, "max_candidates": 3000, "thresh": 0.2, "unclip_ratio": 1.4}}
    );
    try std.testing.expectEqual(@as(u32, 3000), det.postprocess.max_candidates);
    try std.testing.expectEqual([2]u32{ 640, 640 }, det.size);

    const rec = try parseRecognizer(gpa,
        \\{"schema": 1, "kind": "rec", "scripts": ["Arab"],
        \\ "input": {"height": 48, "max_width": 3200, "mean": [0.5, 0.5, 0.5], "std": [0.5, 0.5, 0.5]},
        \\ "dictionary": {"entries": 747, "append_space": true}, "text_direction": "rtl"}
    );
    try std.testing.expectEqual(TextDirection.rtl, rec.text_direction);
    try std.testing.expectError(error.InvalidMaxWidth, parseRecognizer(gpa,
        \\{"schema":1,"kind":"rec","input":{"height":48,"max_width":96,"mean":[0,0,0],"std":[1,1,1]},
        \\ "dictionary":{"entries":1,"append_space":true}}
    ));
    try std.testing.expectError(error.WrongPackKind, parseDetector(gpa,
        \\{"schema": 1, "kind": "rec", "input": {"mean": [0, 0, 0], "std": [1, 1, 1]}}
    ));
}
