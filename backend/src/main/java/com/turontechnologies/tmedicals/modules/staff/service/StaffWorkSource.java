package com.turontechnologies.tmedicals.modules.staff.service;

import com.turontechnologies.tmedicals.modules.staff.dto.StaffWork;
import com.turontechnologies.tmedicals.modules.staff.entity.Department;
import com.turontechnologies.tmedicals.security.Module;
import java.util.Map;
import java.util.Set;

/**
 * One kind of Work tab (contract §11.6). Each module that does the work provides its own. The first
 * source, by {@link #order()}, that {@link #covers} the person is the one shown ({@code workFor} in
 * the prototype's staff screen).
 */
public interface StaffWorkSource {

    int order();

    boolean covers(Map<Module, Integer> perms, Set<Department> departments);

    StaffWork work(String hospitalId, String staffId, int page, int size);
}
