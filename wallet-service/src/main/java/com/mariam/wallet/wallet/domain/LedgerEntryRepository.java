package com.mariam.wallet.wallet.domain;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    @Query("""
            select e from LedgerEntry e join fetch e.transaction
            where e.walletId = :walletId
            order by e.id desc
            """)
    List<LedgerEntry> findLatestForWallet(@Param("walletId") Long walletId, Pageable pageable);

    @Query("""
            select coalesce(sum(case when e.direction = com.mariam.wallet.wallet.domain.EntryDirection.CREDIT
                                     then e.amount else -e.amount end), 0)
            from LedgerEntry e where e.walletId = :walletId
            """)
    BigDecimal ledgerBalanceOf(@Param("walletId") Long walletId);

    @Query("""
            select new com.mariam.wallet.wallet.domain.WalletLedgerBalance(e.walletId,
                   sum(case when e.direction = com.mariam.wallet.wallet.domain.EntryDirection.CREDIT
                            then e.amount else -e.amount end))
            from LedgerEntry e group by e.walletId
            """)
    List<WalletLedgerBalance> ledgerBalancesByWallet();

    @Query("""
            select new com.mariam.wallet.wallet.domain.CurrencyTotals(w.currency,
                   sum(case when e.direction = com.mariam.wallet.wallet.domain.EntryDirection.DEBIT
                            then e.amount else 0 end),
                   sum(case when e.direction = com.mariam.wallet.wallet.domain.EntryDirection.CREDIT
                            then e.amount else 0 end))
            from LedgerEntry e join Wallet w on w.id = e.walletId
            group by w.currency
            """)
    List<CurrencyTotals> totalsByCurrency();
}
