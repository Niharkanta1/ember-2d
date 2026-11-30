package dev.ember2d.kit.procgen;

import com.tngtech.archunit.core.domain.JavaClasses;
import dev.ember2d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Checks kit-procgen against the Android-safety, threading, reflection, file-access and public API rules, and keeps
 * genre words out of it (F-040). Its module dependency (ember-core only) is fixed by its build file.
 */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        JavaClasses classes = EmberArchitectureRules.importProductionClasses("dev.ember2d.kit.procgen");
        List<com.tngtech.archunit.lang.ArchRule> rules =
                new ArrayList<>(EmberArchitectureRules.kitRules("dev.ember2d.kit.procgen"));
        rules.add(EmberArchitectureRules.noGenreWordsRule("dev.ember2d.kit.procgen"));
        return EmberArchitectureRules.asTests(classes, rules);
    }
}
