/**
 * Feature modules (package-by-feature). One sub-package per business domain,
 * e.g. {@code modules.patient}, {@code modules.appointment}.
 *
 * <p>Every module follows the same layout:
 * <pre>
 * modules/&lt;feature&gt;/
 *   controller/   REST endpoints — thin, delegate to service, return ApiResponse
 *   service/      business logic and transactions
 *   repository/   Spring Data JPA interfaces
 *   entity/       JPA entities (extend common.entity.BaseEntity)
 *   dto/          request/response records with jakarta.validation annotations
 *   mapper/       entity &lt;-&gt; DTO mapping
 * </pre>
 *
 * <p>See backend/docs/architecture.md for the full rules.
 */
package com.turontechnologies.tmedicals.modules;
