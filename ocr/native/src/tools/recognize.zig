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

//! Usage: recognize DET_PACK_DIR REC_PACK_DIR IMAGE.rgba WIDTH HEIGHT [page|preview|single_line]

const std = @import("std");
const engine = @import("engine");

pub fn main(init: std.process.Init) !void {
    const gpa = init.gpa;
    const io = init.io;
    var args = std.process.Args.Iterator.init(init.minimal.args);
    _ = args.skip();
    const det_dir = args.next() orelse return usage();
    const rec_dir = args.next() orelse return usage();
    const image_path = args.next() orelse return usage();
    const width = try std.fmt.parseInt(u32, args.next() orelse return usage(), 10);
    const height = try std.fmt.parseInt(u32, args.next() orelse return usage(), 10);
    const mode = std.meta.stringToEnum(engine.Mode, args.next() orelse "page") orelse return usage();

    const cwd = std.Io.Dir.cwd();
    var arena_state = std.heap.ArenaAllocator.init(gpa);
    defer arena_state.deinit();
    const arena = arena_state.allocator();
    const read = struct {
        fn f(a: std.mem.Allocator, i: std.Io, dir: []const u8, name: []const u8) ![]u8 {
            const path = try std.fs.path.join(a, &.{ dir, name });
            return std.Io.Dir.cwd().readFileAlloc(i, path, a, .unlimited);
        }
    }.f;

    const det_model = try cwd.openFile(io, try std.fs.path.join(arena, &.{ det_dir, "model.tflite" }), .{});
    defer det_model.close(io);
    const rec_model = try cwd.openFile(io, try std.fs.path.join(arena, &.{ rec_dir, "model.tflite" }), .{});
    defer rec_model.close(io);

    const session = try engine.Session.create(
        gpa,
        .{ .fd = det_model.handle, .offset = 0, .size = (try det_model.stat(io)).size },
        try read(arena, io, det_dir, "pack.json"),
        .{ .fd = rec_model.handle, .offset = 0, .size = (try rec_model.stat(io)).size },
        try read(arena, io, rec_dir, "pack.json"),
        try read(arena, io, rec_dir, "dict.txt"),
        .gpu,
        .{ .threads = @intCast(@min(4, std.Thread.getCpuCount() catch 1)) },
    );
    defer session.destroy();

    const pixels = try cwd.readFileAlloc(io, image_path, arena, .unlimited);
    if (pixels.len != @as(usize, width) * height * 4) return error.ImageSizeMismatch;
    const view = engine.image.View.whole(.{ .rgba = .{ .pixels = pixels.ptr, .stride = width * 4, .width = width, .height = height } });

    // The first run includes one-time allocation and kernel setup; report the second.
    _ = try session.recognize(view, mode);
    const bytes = try session.recognize(view, mode);
    const header = std.mem.bytesToValue(engine.result.Header, bytes[0..@sizeOf(engine.result.Header)]);
    std.debug.print("detector {s}, {d} lines, detect {d:.1} ms, recognize {d:.1} ms, partial {}\n", .{
        if (header.detector_accelerator == 2) "gpu" else "cpu",
        header.line_count,
        @as(f64, @floatFromInt(header.detect_ns)) / 1e6,
        @as(f64, @floatFromInt(header.recognize_ns)) / 1e6,
        header.flags.partial,
    });
    for (0..header.line_count) |i| {
        const off = header.lines_offset + i * @sizeOf(engine.result.Line);
        const line = std.mem.bytesToValue(engine.result.Line, bytes[off..][0..@sizeOf(engine.result.Line)]);
        const text = bytes[header.text_offset + line.text_offset ..][0..line.text_size];
        std.debug.print("{d:.3}\t({d:.0},{d:.0})\t{s}\n", .{ line.confidence, line.quad[0], line.quad[1], text });
    }
}

fn usage() error{Usage} {
    std.debug.print("usage: recognize DET_PACK_DIR REC_PACK_DIR IMAGE.rgba WIDTH HEIGHT [page|preview|single_line]\n", .{});
    return error.Usage;
}
