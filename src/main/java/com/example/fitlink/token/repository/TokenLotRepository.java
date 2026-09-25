package com.example.fitlink.token.repository;

import com.example.fitlink.token.model.TokenLot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/**
 * Lots are inserted as entities and then only ever read as projections and
 * moved by conditional UPDATEs — see {@link TokenLot}.
 */
public interface TokenLotRepository extends JpaRepository<TokenLot, Long> {

    /** A lot as it stands in the database right now, not as a managed copy. */
    interface LotState {
        Long getId();
        Integer getUnitsTotal();
        Integer getUnitsRemaining();
        BigDecimal getUnitValueEgp();
    }

    /** Oldest first: the order Tokens are spent in. */
    @Query(value = "SELECT id, units_total AS unitsTotal, units_remaining AS unitsRemaining, "
            + "unit_value_egp AS unitValueEgp FROM token_lots "
            + "WHERE client_profile_id = :clientId AND units_remaining > 0 ORDER BY id", nativeQuery = true)
    List<LotState> openLots(@Param("clientId") Long clientId);

    @Query(value = "SELECT id, units_total AS unitsTotal, units_remaining AS unitsRemaining, "
            + "unit_value_egp AS unitValueEgp FROM token_lots WHERE id IN (:ids)", nativeQuery = true)
    List<LotState> states(@Param("ids") Collection<Long> ids);

    /** @return 1, or 0 when the lot no longer has that many */
    @Modifying
    @Query(value = "UPDATE token_lots SET units_remaining = units_remaining - :units "
            + "WHERE id = :id AND units_remaining >= :units", nativeQuery = true)
    int take(@Param("id") Long id, @Param("units") int units);

    /** @return 1, or 0 when it would put back more than the lot ever held */
    @Modifying
    @Query(value = "UPDATE token_lots SET units_remaining = units_remaining + :units "
            + "WHERE id = :id AND units_remaining + :units <= units_total", nativeQuery = true)
    int giveBack(@Param("id") Long id, @Param("units") int units);

    @Query(value = "SELECT COALESCE(SUM(units_remaining * unit_value_egp), 0) FROM token_lots "
            + "WHERE client_profile_id = :clientId", nativeQuery = true)
    BigDecimal valueHeld(@Param("clientId") Long clientId);

    @Query(value = "SELECT COALESCE(SUM(units_remaining), 0) FROM token_lots", nativeQuery = true)
    long unitsOutstanding();

    @Query(value = "SELECT COALESCE(SUM(units_remaining * unit_value_egp), 0) FROM token_lots", nativeQuery = true)
    BigDecimal valueOutstanding();
}
