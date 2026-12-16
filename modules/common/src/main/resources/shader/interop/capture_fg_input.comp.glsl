#version 430 core

layout(local_size_x = 16, local_size_y = 16, local_size_z = 1) in;
layout(binding = 0) uniform sampler2D inputTexture;
layout(binding = 1, OUTPUT_FORMAT) uniform writeonly image2D outputTexture;
layout(location = 0) uniform ivec2 sourceSize;

void main() {
    ivec2 dst = ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = imageSize(outputTexture);
    if (any(greaterThanEqual(dst, size))) return;
    // Use SR's active region, not the dimensions of a shader pack's backing allocation.
    // Point sampling keeps depth and motion on the same surface at discontinuities.
    ivec2 src = ((2 * dst + 1) * sourceSize) / (2 * size);
    src.y = sourceSize.y - 1 - src.y;
    vec4 value = texelFetch(inputTexture, src, 0);
    #ifdef MOTION_VECTOR
    value.y = -value.y;
    #ifdef MOTION_VECTOR_PREPROCESSING_FUNCTION_INJECTED
    value.xy = motionVectorPreprocessing(value.xy);
    #endif
    #endif
    imageStore(outputTexture, dst, value);
}
