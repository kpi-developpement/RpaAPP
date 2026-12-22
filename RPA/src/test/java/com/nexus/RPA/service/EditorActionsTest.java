package com.nexus.RPA.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Every action offered in the step editor must exist in the robot: a missing one used to do nothing, silently. */
class EditorActionsTest {

    @Test
    void everyActionInTheEditorIsImplemented() throws Exception {
        Path service = Path.of("src/main/java/com/nexus/RPA/service");
        String robot = Files.readString(service.resolve("RobotActionExecutor.java")) + Files.readString(service.resolve("PlaybackService.java"));
        String editor = Files.readString(Path.of("../nexus-rpa-ui/src/components/features/StepEditor.tsx"));

        TreeSet<String> missing = new TreeSet<>();
        Matcher m = Pattern.compile("\\{ value: \"([A-Z0-9_]+)\"").matcher(editor);
        int count = 0;
        while (m.find()) {
            count++;
            if (!robot.contains("case \"" + m.group(1) + "\"") && !robot.contains("\"" + m.group(1) + "\".equals(")) missing.add(m.group(1));
        }
        assertTrue(count > 40);
        assertTrue(missing.isEmpty(), "Not implemented: " + missing);
    }
}
