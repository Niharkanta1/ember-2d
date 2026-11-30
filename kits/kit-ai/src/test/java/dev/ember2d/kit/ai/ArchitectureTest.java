package dev.ember2d.kit.ai;

import com.tngtech.archunit.core.domain.JavaClasses;
import dev.ember2d.archtest.EmberArchitectureRules;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Checks kit-ai against the Android-safety, reflection, file-access and public API rules, and keeps genre words out
 * of its core (F-038). Its module dependencies (ember-core and kit-common only) are fixed by its build file.
 */
class ArchitectureTest {

    @TestFactory
    Stream<DynamicTest> moduleRules() {
        JavaClasses classes = EmberArchitectureRules.importProductionClasses("dev.ember2d.kit.ai");
        List<com.tngtech.archunit.lang.ArchRule> rules = new ArrayList<>(EmberArchitectureRules.kitRules("dev.ember2d.kit.ai"));
        rules.add(EmberArchitectureRules.noGenreWordsRule("dev.ember2d.kit.ai"));
        return EmberArchitectureRules.asTests(classes, rules);
    }
}
