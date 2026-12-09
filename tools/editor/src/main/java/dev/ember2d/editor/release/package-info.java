/**
 * Builds and releases from the editor (F-066): the targets and their Gradle tasks
 * ({@link dev.ember2d.editor.release.ReleaseTarget}), pre-flight checks, which Android signing keys are defined (names
 * only, never values), the git commit, the kept releases with SHA-256 checksums
 * ({@link dev.ember2d.editor.release.ReleaseStore}) and the Build panel. Uses {@code health}, {@code project} and
 * {@code ui}; only {@code app} uses it ({@code project}'s task runner takes a plain task path, so there is no
 * cycle).
 */
package dev.ember2d.editor.release;
