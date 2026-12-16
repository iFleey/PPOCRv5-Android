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

pub const geometry = @import("geometry.zig");
pub const image = @import("image.zig");
pub const text_detection = @import("text_detection.zig");
pub const text_recognition = @import("text_recognition.zig");
pub const model_spec = @import("model_spec.zig");

test {
    @import("std").testing.refAllDecls(@This());
}
