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

//! Only the cancellation flag is shared across threads.

const std = @import("std");
const core = @import("core");
const litert = @import("litert");
const result = @import("result.zig");

const geometry = core.geometry;
const image = core.image;
const text_detection = core.text_detection;
const text_recognition = core.text_recognition;
const model_spec = core.model_spec;

pub const ModelSource = struct {
    fd: c_int,
    offset: usize,
    size: usize,
};

pub const Mode = enum(u32) {
    page = 0,
    preview = 1,
    single_line = 2,
};

pub const Session = struct {
    gpa: std.mem.Allocator,
    env: litert.Environment,
    detector: Detector,
    recognizer: Recognizer,
    cancelled: std.atomic.Value(bool) = .init(false),

    boxes: std.ArrayList(text_detection.Box) = .empty,
    detection: text_detection.Workspace = .{},
    chars: std.ArrayList(text_recognition.Char) = .empty,
    builder: result.Builder = .{},

    pub fn create(
        gpa: std.mem.Allocator,
        detector_model: ModelSource,
        detector_spec: []const u8,
        recognizer_model: ModelSource,
        recognizer_spec: []const u8,
        dictionary: []const u8,
        detector_accelerator: litert.Accelerator,
        cpu: litert.CpuOptions,
    ) !*Session {
        const self = try gpa.create(Session);
        errdefer gpa.destroy(self);
        self.* = .{ .gpa = gpa, .env = try litert.Environment.create(), .detector = undefined, .recognizer = undefined };
        errdefer self.env.deinit();
        self.detector = try .init(gpa, self.env, detector_model, detector_spec, detector_accelerator, cpu);
        errdefer self.detector.deinit(gpa);
        self.recognizer = try .init(gpa, self.env, recognizer_model, recognizer_spec, dictionary, cpu);
        errdefer self.recognizer.deinit(gpa);
        try self.detector.compiled.setCancellation(self, isCancelled);
        try self.recognizer.compiled.setCancellation(self, isCancelled);
        return self;
    }

    pub fn destroy(self: *Session) void {
        const gpa = self.gpa;
        self.trim();
        self.recognizer.deinit(gpa);
        self.detector.deinit(gpa);
        self.env.deinit();
        gpa.destroy(self);
    }

    pub fn trim(self: *Session) void {
        const gpa = self.gpa;
        self.boxes.deinit(gpa);
        self.detection.deinit(gpa);
        self.chars.deinit(gpa);
        self.builder.deinit(gpa);
        self.recognizer.trim(gpa);
        self.boxes = .empty;
        self.detection = .{};
        self.chars = .empty;
        self.builder = .{};
    }

    fn isCancelled(data: ?*anyopaque) callconv(.c) bool {
        const self: *Session = @ptrCast(@alignCast(data.?));
        return self.cancelled.load(.acquire);
    }

    fn checkCancelled(self: *Session) error{Cancelled}!void {
        if (self.cancelled.load(.acquire)) return error.Cancelled;
    }

    /// The session owns the returned bytes until the next recognition, trim or destroy.
    pub fn recognize(self: *Session, view: image.View, mode: Mode) ![]const u8 {
        // LiteRT reports an interrupted run as a generic runtime failure.
        return self.readAll(view, mode) catch |err| if (self.cancelled.load(.acquire)) error.Cancelled else err;
    }

    fn readAll(self: *Session, view: image.View, mode: Mode) ![]const u8 {
        const start = now();
        self.builder.reset();
        self.boxes.clearRetainingCapacity();

        var header: result.Header = .{
            .view_width = view.width(),
            .view_height = view.height(),
            .detector_accelerator = @intCast(@backingInt(self.detector.accelerator)),
            .recognizer_accelerator = @intCast(@backingInt(litert.Accelerator.cpu)),
            .line_count = 0,
            .char_count = 0,
            .lines_offset = 0,
            .chars_offset = 0,
            .text_offset = 0,
            .text_size = 0,
            .detect_ns = 0,
            .recognize_ns = 0,
            .total_ns = 0,
        };

        const vw: f32 = @floatFromInt(view.width());
        const vh: f32 = @floatFromInt(view.height());
        if (mode == .single_line) {
            try self.boxes.append(self.gpa, .{ .quad = .{ .{ .x = 0, .y = 0 }, .{ .x = vw, .y = 0 }, .{ .x = vw, .y = vh }, .{ .x = 0, .y = vh } }, .score = 1 });
        } else {
            const tiling = if (mode == .preview)
                text_detection.tileToFit(view.width(), view.height(), self.detector.width, self.detector.height)
            else
                text_detection.tileForPage(view.width(), view.height(), self.detector.width, self.detector.height);
            header.flags.partial = try self.detect(view, tiling);
        }
        const detected = now();
        header.detect_ns = detected - start;

        for (self.boxes.items) |box| {
            try self.checkCancelled();
            try self.readLine(view, box);
        }
        geometry.sortReadingOrder(result.Line, self.builder.lines.items, lineQuad);
        const finished = now();
        header.recognize_ns = finished - detected;
        header.total_ns = finished - start;
        return self.builder.finish(self.gpa, header);
    }

    fn detect(self: *Session, view: image.View, tiling: text_detection.Tiling) !bool {
        const d = &self.detector;
        var partial = false;
        for (0..tiling.count()) |t| {
            try self.checkCancelled();
            const tile_to_view = tiling.tileToView(@intCast(t));
            const input = try d.input.lockForWrite(d.width * d.height * 3);
            const sampled = image.sampleTile(view, tile_to_view, d.axes[0..d.width], d.axes[d.width..], d.spec.normalization, input);
            d.input.unlock();
            if (!sampled) continue;
            try d.compiled.run(&.{d.input}, &.{d.output});
            const prob = try d.output.lockForRead(d.width * d.height);
            defer d.output.unlock();
            const first = self.boxes.items.len;
            partial = try text_detection.findBoxes(self.gpa, &self.detection, prob, d.width, d.height, d.spec.postprocess, &self.boxes) or partial;
            for (self.boxes.items[first..]) |*b| {
                for (&b.quad) |*p| {
                    const v = tile_to_view.apply(p.x, p.y);
                    p.* = .{
                        .x = std.math.clamp(v.x, 0, @as(f32, @floatFromInt(view.width()))),
                        .y = std.math.clamp(v.y, 0, @as(f32, @floatFromInt(view.height()))),
                    };
                }
                b.tile = @intCast(t);
            }
        }
        if (tiling.count() > 1) text_detection.mergeAcrossTiles(&self.boxes);
        return partial;
    }

    fn readLine(self: *Session, view: image.View, box: text_detection.Box) !void {
        const r = &self.recognizer;
        const plan = text_recognition.planLine(box.quad, r.spec.height);

        self.chars.clearRetainingCapacity();
        var begin: u32 = 0;
        while (true) {
            try self.checkCancelled();
            const width = @min(r.spec.max_width, plan.width - begin);
            const x: f32 = @floatFromInt(begin);
            const transform = if (begin == 0) plan.to_view else plan.to_view.compose(geometry.Matrix.scaleTranslate(1, 1, x, 0));
            const output = try r.run(self.gpa, view, width, transform);
            try text_recognition.decode(self.gpa, output.probs, output.steps, r.dictionary.classes(), @floatFromInt(width), x, &self.chars);
            if (begin + width == plan.width) break;
            begin += width - text_recognition.segment_overlap;
        }
        if (self.chars.items.len == 0) return;
        if (r.spec.text_direction == .rtl) text_recognition.reverseRightToLeft(r.dictionary, self.chars.items);

        const b = &self.builder;
        const text_start: u32 = @intCast(b.text.items.len);
        const first_char: u32 = @intCast(b.chars.items.len);
        const w: f32 = @floatFromInt(plan.width);
        for (self.chars.items) |c| {
            const t = r.dictionary.text(c.class);
            try b.chars.append(self.gpa, .{
                .begin = c.begin / w,
                .end = c.end / w,
                .text_offset = @as(u32, @intCast(b.text.items.len)) - text_start,
                .text_size = @intCast(t.len),
            });
            try b.text.appendSlice(self.gpa, t);
        }
        var quad: [8]f32 = undefined;
        for (box.quad, 0..) |p, i| {
            quad[2 * i] = p.x;
            quad[2 * i + 1] = p.y;
        }
        try b.lines.append(self.gpa, .{
            .quad = quad,
            .confidence = text_recognition.confidence(self.chars.items),
            .detection_score = box.score,
            .text_offset = text_start,
            .text_size = @as(u32, @intCast(b.text.items.len)) - text_start,
            .first_char = first_char,
            .char_count = @intCast(self.chars.items.len),
        });
    }

    fn lineQuad(line: result.Line) geometry.Quad {
        var q: geometry.Quad = undefined;
        for (&q, 0..) |*p, i| p.* = .{ .x = line.quad[2 * i], .y = line.quad[2 * i + 1] };
        return q;
    }
};

const Detector = struct {
    model: litert.Model,
    compiled: litert.CompiledModel,
    accelerator: litert.Accelerator,
    spec: model_spec.DetectorSpec,
    axes: []image.Axis,
    input: litert.TensorBuffer,
    output: litert.TensorBuffer,
    width: u32,
    height: u32,

    fn init(gpa: std.mem.Allocator, env: litert.Environment, source: ModelSource, spec_json: []const u8, preferred: litert.Accelerator, cpu: litert.CpuOptions) !Detector {
        const spec = try model_spec.parseDetector(gpa, spec_json);
        const model = try litert.Model.fromFd(env, source.fd, source.offset, source.size);
        errdefer model.deinit();
        const compiled, const accelerator = try compile(env, model, preferred, cpu);
        errdefer compiled.deinit();

        const height = spec.size[0];
        const width = spec.size[1];
        const in_layout = try compiled.inputLayout(0);
        const want = [_]i32{ 1, @intCast(height), @intCast(width), 3 };
        if (!std.mem.eql(i32, in_layout.dims(), &want)) return error.ModelSpecMismatch;
        const out_layout = try compiled.outputLayout(false);
        if (out_layout.elementCount() != @as(usize, width) * height) return error.ModelSpecMismatch;

        const input = try litert.TensorBuffer.forInput(env, compiled, 0, in_layout);
        errdefer input.deinit();
        const output = try litert.TensorBuffer.forOutput(env, compiled, 0, out_layout);
        errdefer output.deinit();
        return .{
            .axes = try gpa.alloc(image.Axis, @as(usize, width) + height),
            .model = model,
            .compiled = compiled,
            .accelerator = accelerator,
            .spec = spec,
            .input = input,
            .output = output,
            .width = width,
            .height = height,
        };
    }

    // Reject partial delegation to avoid transfers between CPU and GPU partitions.
    fn compile(env: litert.Environment, model: litert.Model, preferred: litert.Accelerator, cpu: litert.CpuOptions) litert.Error!struct { litert.CompiledModel, litert.Accelerator } {
        if (preferred == .gpu) gpu: {
            const compiled = litert.CompiledModel.create(env, model, .gpu, cpu) catch break :gpu;
            if (compiled.isNonCpuFullyAccelerated() catch false) return .{ compiled, .gpu };
            compiled.deinit();
        }
        return .{ try litert.CompiledModel.create(env, model, .cpu, cpu), .cpu };
    }

    fn deinit(self: *Detector, gpa: std.mem.Allocator) void {
        gpa.free(self.axes);
        self.output.deinit();
        self.input.deinit();
        self.compiled.deinit();
        self.model.deinit();
    }
};

const Recognizer = struct {
    model: litert.Model,
    compiled: litert.CompiledModel,
    spec: model_spec.RecognizerSpec,
    dictionary_bytes: []u8,
    dictionary_entries: [][]const u8,
    dictionary: text_recognition.Dictionary,
    input: []align(litert.host_alignment) f32 = &.{},
    output: []align(litert.host_alignment) f32 = &.{},
    width: u32 = 0,
    steps: usize = 0,

    const Output = struct { probs: []const f32, steps: usize };

    fn init(gpa: std.mem.Allocator, env: litert.Environment, source: ModelSource, spec_json: []const u8, dictionary: []const u8, cpu: litert.CpuOptions) !Recognizer {
        const spec = try model_spec.parseRecognizer(gpa, spec_json);
        const bytes = try gpa.dupe(u8, dictionary);
        errdefer gpa.free(bytes);
        if (text_recognition.Dictionary.countEntries(bytes) != spec.dictionary_entries) return error.DictionaryMismatch;
        const entries = try gpa.alloc([]const u8, spec.dictionary_entries);
        errdefer gpa.free(entries);
        const dict = try text_recognition.Dictionary.parse(bytes, spec.append_space, entries);

        const model = try litert.Model.fromFd(env, source.fd, source.offset, source.size);
        errdefer model.deinit();
        const compiled = try litert.CompiledModel.create(env, model, .cpu, cpu);
        errdefer compiled.deinit();
        const in_layout = try compiled.inputLayout(0);
        const d = in_layout.dims();
        if (d.len != 4 or d[1] != spec.height or d[3] != 3) return error.ModelSpecMismatch;
        try compiled.resizeInput(0, &.{ 1, @intCast(spec.height), 320, 3 });
        const out = try compiled.outputLayout(true);
        const od = out.dims();
        if (od.len != 3 or od[2] != dict.classes()) return error.DictionaryMismatch;
        return .{
            .model = model,
            .compiled = compiled,
            .spec = spec,
            .dictionary_bytes = bytes,
            .dictionary_entries = entries,
            .dictionary = dict,
        };
    }

    fn deinit(self: *Recognizer, gpa: std.mem.Allocator) void {
        self.trim(gpa);
        self.compiled.deinit();
        self.model.deinit();
        gpa.free(self.dictionary_entries);
        gpa.free(self.dictionary_bytes);
    }

    fn trim(self: *Recognizer, gpa: std.mem.Allocator) void {
        gpa.free(self.input);
        gpa.free(self.output);
        self.input = &.{};
        self.output = &.{};
    }

    fn run(self: *Recognizer, gpa: std.mem.Allocator, view: image.View, width: u32, to_view: geometry.Matrix) !Output {
        const h = self.spec.height;
        const dims = [_]i32{ 1, @intCast(h), @intCast(width), 3 };
        if (width != self.width) {
            try self.compiled.resizeInput(0, &dims);
            const out = try self.compiled.outputLayout(true);
            self.steps = @intCast(out.dims()[1]);
            self.width = width;
        }
        const in_len = @as(usize, width) * h * 3;
        const out_len = self.steps * self.dictionary.classes();
        try grow(gpa, &self.input, in_len);
        try grow(gpa, &self.output, out_len);
        image.sample(view, to_view, width, h, self.spec.normalization, self.input[0..in_len]);
        const in_buf = try litert.TensorBuffer.fromHost(litert.Layout.init(&dims), self.input[0..in_len]);
        defer in_buf.deinit();
        const out_dims = [_]i32{ 1, @intCast(self.steps), @intCast(self.dictionary.classes()) };
        const out_buf = try litert.TensorBuffer.fromHost(litert.Layout.init(&out_dims), self.output[0..out_len]);
        defer out_buf.deinit();
        try self.compiled.run(&.{in_buf}, &.{out_buf});
        return .{ .probs = self.output[0..out_len], .steps = self.steps };
    }

    // Leave XNN_EXTRA_BYTES readable before a possible allocator guard page.
    const overread_slack = litert.host_alignment / @sizeOf(f32);

    fn grow(gpa: std.mem.Allocator, buffer: *[]align(litert.host_alignment) f32, len: usize) !void {
        if (buffer.len >= len + overread_slack) return;
        gpa.free(buffer.*);
        buffer.* = &.{};
        buffer.* = try gpa.alignedAlloc(f32, .fromByteUnits(litert.host_alignment), len + overread_slack);
    }
};

fn now() u64 {
    var ts: std.c.timespec = undefined;
    _ = std.c.clock_gettime(.MONOTONIC, &ts);
    return @as(u64, @intCast(ts.sec)) * std.time.ns_per_s + @as(u64, @intCast(ts.nsec));
}
