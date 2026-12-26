package com.turontechnologies.tmedicals.modules.dashboard.service;

import com.turontechnologies.tmedicals.security.AuthenticatedUser;

/**
 * Implemented by each module that puts something on the dashboard, from its own data. Each one checks the
 * caller's levels itself and adds nothing they may not see. Runs in a read-only transaction.
 */
public interface DashboardSource {

    void contribute(DashboardParts parts, AuthenticatedUser me);
}
