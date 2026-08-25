package com.example.fitlink.nutrition.model;

/** Where a client's request to their coach stands. Shared by diet-plan and
 *  grocery-list requests — the same handshake, twice. */
public enum DietPlanRequestStatus {
    /** Waiting on the coach. Blocks a second request for the same day. */
    PENDING,
    /** The coach wrote it; the DietPlan or GroceryList for that day now
     *  exists. */
    FULFILLED,
    /** Turned down with a reason. Does not block asking again for that day —
     *  the coach may simply have been unavailable when first asked. */
    DECLINED
}
