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

//!   zig build -Dndk=<NDK> -Dlitert-lib=<dir with libLiteRt.so>    the Android library
//!   zig build test                                                core unit tests on the host
//!   zig build tools -Dlitert-lib=<dir with host libLiteRt>         zig-out/bin/recognize
//!   zig build tools -Dndk=<NDK> -Dlitert-lib=<dir>                 the same tool for Android

const std = @import("std");

const android_api = 33;

pub fn build(b: *std.Build) void {
    const optimize = b.standardOptimizeOption(.{});
    const ndk = b.option([]const u8, "ndk", "Android NDK root; builds the Android library");
    const litert_lib = b.option([]const u8, "litert-lib", "Directory holding the LiteRT shared library to link");

    const host = b.graph.host;
    const core_tests = b.addTest(.{ .root_module = b.createModule(.{
        .root_source_file = b.path("src/core/core.zig"),
        .target = host,
        .optimize = optimize,
    }) });
    b.step("test", "Run core unit tests on the host").dependOn(&b.addRunArtifact(core_tests).step);

    const ndk_root = ndk orelse {
        if (litert_lib) |lib_dir| {
            const tool = recognizeTool(b, host, optimize, lib_dir);
            tool.root_module.addRPath(.{ .cwd_relative = lib_dir });
            b.step("tools", "Install host tools such as zig-out/bin/recognize").dependOn(&b.addInstallArtifact(tool, .{}).step);
        }
        return;
    };
    const lib_dir = litert_lib orelse @panic("-Dlitert-lib is required with -Dndk");
    const target = b.resolveTargetQuery(.{
        .cpu_arch = .aarch64,
        .os_tag = .linux,
        .abi = .android,
        .android_api_level = android_api,
    });
    const host_tag = switch (host.result.os.tag) {
        .macos => "darwin-x86_64", // also the name on Apple silicon
        .linux => "linux-x86_64",
        .windows => "windows-x86_64",
        else => @panic("unsupported build host"),
    };
    const sysroot = b.fmt("{s}/toolchains/llvm/prebuilt/{s}/sysroot", .{ ndk_root, host_tag });
    const sys_lib = b.fmt("{s}/usr/lib/aarch64-linux-android/{d}", .{ sysroot, android_api });

    const ndk_c = b.addTranslateC(.{
        .root_source_file = b.path("src/android/ndk.h"),
        .target = target,
        .optimize = optimize,
        .link_libc = false,
    });
    // bionic rejects target triples without an API level, which translate-c passes.
    ndk_c.defineCMacro("__ANDROID_MIN_SDK_VERSION__", b.fmt("{d}", .{android_api}));
    ndk_c.defineCMacro("BIONIC_IOCTL_NO_SIGNEDNESS_OVERLOAD", null);
    ndk_c.addSystemIncludePath(.{ .cwd_relative = b.fmt("{s}/usr/include", .{sysroot}) });
    ndk_c.addSystemIncludePath(.{ .cwd_relative = b.fmt("{s}/usr/include/aarch64-linux-android", .{sysroot}) });
    // bionic's limits.h ends in #include_next, which would otherwise reach the host SDK.
    ndk_c.addSystemIncludePath(b.path("src/android/include_next_stop"));

    const jni = b.createModule(.{
        .root_source_file = b.path("src/android/jni.zig"),
        .target = target,
        .optimize = optimize,
        .link_libc = true,
        .imports = &.{
            .{ .name = "ndk", .module = ndk_c.createModule() },
            .{ .name = "engine", .module = engineModule(b, target, optimize, lib_dir) },
        },
    });
    jni.addLibraryPath(.{ .cwd_relative = sys_lib });
    jni.linkSystemLibrary("jnigraphics", .{});

    const libc_file = b.addWriteFiles().add("libc.txt", b.fmt(
        \\include_dir={0s}/usr/include
        \\sys_include_dir={0s}/usr/include/aarch64-linux-android
        \\cc_dir={1s}
        \\crt_dir={1s}
        \\msvc_lib_dir=
        \\kernel32_lib_dir=
        \\darwin_sdk_dir=
        \\
    , .{ sysroot, sys_lib }));

    const lib = b.addLibrary(.{ .linkage = .dynamic, .name = "ppocr", .root_module = jni });
    lib.setLibCFile(libc_file);
    lib.link_z_max_page_size = 16384;
    b.installArtifact(lib);

    // Run from adb shell with libLiteRt.so beside it and LD_LIBRARY_PATH pointing there.
    const tool = recognizeTool(b, target, optimize, lib_dir);
    tool.setLibCFile(libc_file);
    tool.pie = true;
    b.step("tools", "Install zig-out/bin/recognize for Android").dependOn(&b.addInstallArtifact(tool, .{}).step);
}

fn recognizeTool(b: *std.Build, target: std.Build.ResolvedTarget, optimize: std.builtin.OptimizeMode, litert_lib: []const u8) *std.Build.Step.Compile {
    return b.addExecutable(.{ .name = "recognize", .root_module = b.createModule(.{
        .root_source_file = b.path("src/tools/recognize.zig"),
        .target = target,
        .optimize = optimize,
        .link_libc = true,
        .imports = &.{.{ .name = "engine", .module = engineModule(b, target, optimize, litert_lib) }},
    }) });
}

fn engineModule(b: *std.Build, target: std.Build.ResolvedTarget, optimize: std.builtin.OptimizeMode, litert_lib: []const u8) *std.Build.Module {
    const core = b.createModule(.{ .root_source_file = b.path("src/core/core.zig"), .target = target, .optimize = optimize });
    const litert = b.createModule(.{ .root_source_file = b.path("src/litert/litert.zig"), .target = target, .optimize = optimize, .link_libc = true });
    litert.addLibraryPath(.{ .cwd_relative = litert_lib });
    litert.linkSystemLibrary("LiteRt", .{});
    return b.createModule(.{
        .root_source_file = b.path("src/engine/engine.zig"),
        .target = target,
        .optimize = optimize,
        .link_libc = true,
        .imports = &.{ .{ .name = "core", .module = core }, .{ .name = "litert", .module = litert } },
    });
}
