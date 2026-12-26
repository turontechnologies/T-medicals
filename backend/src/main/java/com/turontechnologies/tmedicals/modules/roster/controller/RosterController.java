package com.turontechnologies.tmedicals.modules.roster.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.modules.roster.dto.CopyWeekInput;
import com.turontechnologies.tmedicals.modules.roster.dto.RosterView;
import com.turontechnologies.tmedicals.modules.roster.dto.ShiftsInput;
import com.turontechnologies.tmedicals.modules.roster.dto.StaffShifts;
import com.turontechnologies.tmedicals.modules.roster.service.RosterService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contract §12.1–12.3, plus a staff member's shifts (§11.7). */
@Tag(name = "Roster")
@RestController
@RequestMapping("${app.api.base-path}")
@RequiredArgsConstructor
public class RosterController {

    private final RosterService roster;

    @GetMapping("/roster")
    public ApiResponse<RosterView> week(@RequestParam(required = false) String week,
            @RequestParam(required = false) String department) {
        return ApiResponse.ok(roster.week(week, department));
    }

    @PutMapping("/roster/shifts")
    public ApiResponse<RosterView> set(@RequestBody ShiftsInput input) {
        return ApiResponse.ok("Roster updated.", roster.set(input));
    }

    @PostMapping("/roster/copy-week")
    public ApiResponse<RosterView> copyWeek(@RequestBody CopyWeekInput input) {
        RosterView view = roster.copyWeek(input);
        return ApiResponse.ok("Copied " + view.copied() + (view.copied() == 1 ? " shift." : " shifts."), view);
    }

    @GetMapping("/staff/{id}/shifts")
    public ApiResponse<StaffShifts> forStaff(@PathVariable String id, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ApiResponse.ok(roster.forStaff(id, from, to));
    }
}
