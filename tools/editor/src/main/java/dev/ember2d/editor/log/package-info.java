/**
 * Editor logging (F-069): one log file per session under {@code ~/.ember2d/editor/logs/}, Problems lines logged when
 * they appear, and the frame guard that logs an error while drawing and keeps the editor running. Uses the runtime's
 * {@code Log}/{@code LogConfig} and {@code ember-desktop}'s {@code FileLogSink}; no other editor package.
 */
package dev.ember2d.editor.log;
