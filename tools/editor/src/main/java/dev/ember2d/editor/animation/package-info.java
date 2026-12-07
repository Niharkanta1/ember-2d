/**
 * The Animation tab (F-058): clip sets ({@code *.clips.json}) and state machines ({@code *.asm.json}) held losslessly
 * ({@link dev.ember2d.editor.animation.ClipsDocument}, {@link dev.ember2d.editor.animation.AsmDocument}), checked by
 * the runtime's own parsers ({@link dev.ember2d.editor.animation.AnimationValidator} over
 * {@link dev.ember2d.editor.animation.AnimationAssets}), and run by the runtime's own systems
 * ({@link dev.ember2d.editor.animation.AsmSimulator}); the tab with its graph and preview, and the New Animation and
 * Make Clips dialogs. Uses {@code io} and the public {@code dev.ember2d.animation} API; no engine internals.
 */
package dev.ember2d.editor.animation;
