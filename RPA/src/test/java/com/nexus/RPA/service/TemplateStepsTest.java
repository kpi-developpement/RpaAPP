package com.nexus.RPA.service;

import com.nexus.RPA.dto.RpaDtos.StepDto;
import com.nexus.RPA.dto.RpaDtos.TemplateDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Steps changed one by one during a paused run. Rolled back at the end. */
@SpringBootTest
@Transactional
class TemplateStepsTest {

    @Autowired
    private TemplateService templates;

    private List<String> actions() {
        return templates.getTemplateByNameAndUser("STEPS_TEST", "admin").getSteps().stream().map(s -> s.getOrderIndex() + s.getActionName()).toList();
    }

    @Test
    void stepsAreInsertedAndRemovedInPlace() {
        TemplateDto t = new TemplateDto();
        t.setName("STEPS_TEST");
        t.setSteps(List.of(PlaybackServiceTest.step("ACTION", "ESC", null, 1), PlaybackServiceTest.step("ACTION", "ENTER", null, 1)));
        t.getSteps().get(0).setOrderIndex(0);
        t.getSteps().get(1).setOrderIndex(1);
        List<StepDto> saved = templates.saveTemplate(t, "admin").getSteps();
        Long esc = saved.get(0).getId(), enter = saved.get(1).getId();

        List<Long> rows = templates.insertStep(enter, true, PlaybackServiceTest.step("ACTION", "TAB", null, 2));
        assertEquals(List.of(esc, enter), List.of(rows.get(0), rows.get(2)));
        assertEquals(List.of("0ESC", "1TAB", "2ENTER"), actions());

        assertEquals(2, templates.removeStep(esc).size());
        assertEquals(List.of("0TAB", "1ENTER"), actions());
        assertTrue(templates.insertStep(esc, false, PlaybackServiceTest.step("ACTION", "TAB", null, 2)).isEmpty());
        templates.removeStep(enter);
        assertThrows(IllegalStateException.class, () -> templates.removeStep(rows.get(1)));
    }
}
