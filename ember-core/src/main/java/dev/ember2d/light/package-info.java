/**
 * 2D lighting (F-031, ADR-023): a lightmap built in a render pass and multiplied over the render layers before a
 * composite layer. Ambient and directional light in {@link dev.ember2d.light.LightingEnvironment}, point lights and
 * spotlights as {@link dev.ember2d.light.Light} components, occluders as {@link dev.ember2d.light.LightOccluder}
 * components; set up per scene with {@link dev.ember2d.light.Lighting}.
 */
package dev.ember2d.light;
