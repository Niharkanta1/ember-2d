package dev.ember2d.editor.levelgen;

import dev.ember2d.core.Log;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.StepSetup;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/**
 * A game's own steps for the Level Graph tab (F-075): the built-in steps plus what the game's {@link StepSetup}
 * classes register, loaded from the game's runtime classpath (written by a Gradle task, {@link #initScript}) in a
 * class loader of their own whose parent is the editor's, so kit-procgen's types are shared. Close it when the game
 * closes.
 */
public final class GameSteps implements AutoCloseable {

    private static final Log LOG = Log.get("editor.levelgen");
    /** The Gradle task the init script adds to the game's {@code core} project. */
    public static final String TASK = "emberLevelgenClasspath";

    private static final GameSteps BUILT_IN = new GameSteps(List.of(), null, null, false);

    private final List<StepSetup> setups;
    private final String problem;
    private final URLClassLoader loader;
    private final boolean loaded;

    private GameSteps(List<StepSetup> setups, String problem, URLClassLoader loader, boolean loaded) {
        this.setups = List.copyOf(setups);
        this.problem = problem;
        this.loader = loader;
        this.loaded = loaded;
    }

    /** The built-in steps only (the game's classes are not loaded). */
    public static GameSteps builtIn() {
        return BUILT_IN;
    }

    /** The built-in steps and every {@link StepSetup} a class loader finds (its own loader is not closed). */
    public static GameSteps of(ClassLoader classes) {
        List<StepSetup> found = new ArrayList<>();
        String problem = find(classes, found);
        return new GameSteps(found, problem, null, true);
    }

    /**
     * Loads the game's setups from a classpath file (one entry per line, as {@link #initScript} writes).
     *
     * @throws IOException when the file cannot be read
     */
    public static GameSteps load(Path classpathFile) throws IOException {
        List<URL> urls = new ArrayList<>();
        for (String line : Files.readAllLines(classpathFile, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            Path p = Path.of(line.trim());
            if (Files.exists(p)) {
                try {
                    urls.add(p.toUri().toURL());
                } catch (MalformedURLException e) {
                    throw new IOException("Bad classpath entry " + line, e);
                }
            }
        }
        URLClassLoader loader = new URLClassLoader("ember-game-steps", urls.toArray(new URL[0]),
                GameSteps.class.getClassLoader());
        List<StepSetup> found = new ArrayList<>();
        String problem = find(loader, found);
        GameSteps steps = new GameSteps(found, problem, loader, true);
        LOG.info("Game steps: " + (found.isEmpty() ? "no StepSetup on the game's classpath (built-in steps only)"
                : steps.setups()) + " from " + urls.size() + " classpath entries");
        return steps;
    }

    /** Finds the setups and checks that each registers (into a throwaway registry); returns the problem or null. */
    private static String find(ClassLoader classes, List<StepSetup> found) {
        try {
            Iterator<StepSetup> it = ServiceLoader.load(StepSetup.class, classes).iterator();
            while (it.hasNext()) {
                StepSetup s = it.next();
                StepRegistry check = new StepRegistry();
                ProcgenKit.register(check);
                s.register(check);
                found.add(s);
            }
            return null;
        } catch (ServiceConfigurationError | RuntimeException | LinkageError e) {
            LOG.warn("The game's StepSetup failed", e);
            return "The game's StepSetup failed: " + e;
        }
    }

    /**
     * A Gradle init script adding {@link #TASK} to the game's {@code core} project: it compiles the game and writes its
     * runtime classpath, one entry per line, to {@code out}.
     *
     * @param coreProject the Gradle path of the game's core project, for example {@code :demos:demo-x:core}
     */
    public static String initScript(String coreProject, Path out) {
        if (!coreProject.matches("[A-Za-z0-9_:\\-]+")) {
            throw new IllegalArgumentException("Not a Gradle project path: " + coreProject);
        }
        String file = out.toAbsolutePath().normalize().toString().replace('\\', '/').replace("'", "\\'");
        return "// Written by the Ember2D editor (F-075): the game's classpath for the Level Graph preview.\n"
                + "allprojects { p ->\n"
                + "    if (p.path == '" + coreProject + "') {\n"
                + "        p.afterEvaluate {\n"
                + "            p.tasks.register('" + TASK + "') { t ->\n"
                + "                t.dependsOn p.tasks.named('classes')\n"
                + "                t.doLast {\n"
                + "                    def f = new File('" + file + "')\n"
                + "                    f.parentFile.mkdirs()\n"
                + "                    f.text = p.sourceSets.main.runtimeClasspath.files.collect { it.absolutePath }"
                + ".join('\\n')\n"
                + "                }\n"
                + "            }\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    /** A new registry: the built-in steps plus what the game's setups register. */
    public StepRegistry registry() {
        StepRegistry r = new StepRegistry();
        ProcgenKit.register(r);
        for (StepSetup s : setups) {
            s.register(r);
        }
        return r;
    }

    /** The class names of the setups found. */
    public List<String> setups() {
        return setups.stream().map(s -> s.getClass().getName()).toList();
    }

    /** Whether the game's classes were looked at (false for {@link #builtIn()}). */
    public boolean loaded() {
        return loaded;
    }

    /** Why the game's setups failed, or null. */
    public String problem() {
        return problem;
    }

    @Override
    public void close() {
        if (loader != null) {
            try {
                loader.close();
            } catch (IOException e) {
                LOG.debug("Closing the game's class loader: " + e.getMessage());
            }
        }
    }
}
