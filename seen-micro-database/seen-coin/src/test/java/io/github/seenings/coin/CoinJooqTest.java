package io.github.seenings.coin;

import org.junit.jupiter.api.TestInstance;
import io.github.seenings.account.service.CoinAccountBalanceService;
import io.github.seenings.account.service.CoinAccountService;
import io.github.seenings.account.service.CoinAccountUserService;
import io.github.seenings.account.service.CoinSysAccountBalanceService;
import io.github.seenings.coin.enumeration.AccountType;
import io.github.seenings.coin.repository.CoinBalanceRepository;
import io.github.seenings.coin.repository.CoinBookRepository;
import io.github.seenings.coin.repository.TradeAndBusiRepository;
import io.github.seenings.coin.repository.impl.CoinBalanceRepositoryImpl;
import io.github.seenings.coin.repository.impl.CoinBookRepositoryImpl;
import io.github.seenings.coin.repository.impl.TradeAndBusiRepositoryImpl;
import io.github.seenings.coin.service.impl.CoinAccountBalancePOServiceImpl;
import io.github.seenings.coin.service.impl.CoinAccountServiceImpl;
import io.github.seenings.coin.service.impl.CoinAccountUserPOServiceImpl;
import io.github.seenings.coin.service.impl.CoinSysAccountBalancePOServiceImpl;
import io.github.seenings.coin.service.impl.CoinTradePOServiceImpl;
import io.github.seenings.trade.service.CoinTradeService;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 seen-coin 持久化层切换到 jOOQ 后逻辑一致。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class CoinJooqTest {
    private Connection connection;
    private DSLContext dsl;
    private CoinBalanceRepository balanceRepo;
    private CoinBookRepository bookRepo;
    private TradeAndBusiRepository tradeBusiRepo;
    private CoinAccountService accountService;
    private CoinAccountBalanceService accountBalanceService;
    private CoinAccountUserService accountUserService;
    private CoinSysAccountBalanceService sysBalanceService;
    private CoinTradeService tradeService;

    @BeforeAll
    public void setUp() throws Exception {
        connection = DriverManager.getConnection("jdbc:h2:mem:coindb;DB_CLOSE_DELAY=-1", "sa", "");
        dsl = DSL.using(connection, SQLDialect.H2);
        dsl.execute("create table coin_balance (debit_or_credit_id bigint primary key, balance bigint, transaction_time timestamp)");
        dsl.execute("create table coin_book (trade_id bigint auto_increment primary key, amount bigint, debit_id bigint, credit_id bigint, transaction_time timestamp)");
        dsl.execute("create table trade_and_busi (trade_id bigint primary key, busi_id bigint, trade_time timestamp)");
        dsl.execute("create table coin_account (id bigint auto_increment primary key, account_type int, create_time timestamp)");
        dsl.execute("create table coin_account_balance (id int auto_increment primary key, account_id bigint, coin_amount int, change_time timestamp, update_time timestamp, create_time timestamp)");
        dsl.execute("create table coin_account_user (account_id bigint, user_id bigint, create_time timestamp)");
        dsl.execute("create table coin_sys_account_balance (id int auto_increment primary key, account_id bigint, coin_amount int, change_time timestamp, update_time timestamp, create_time timestamp)");
        dsl.execute("create table coin_trade (id int auto_increment primary key, in_account_id bigint, out_account_id bigint, coin_amount int, description varchar(100), trade_time timestamp, create_time timestamp)");

        balanceRepo = new CoinBalanceRepositoryImpl(dsl);
        bookRepo = new CoinBookRepositoryImpl(dsl);
        tradeBusiRepo = new TradeAndBusiRepositoryImpl(dsl);
        accountService = new CoinAccountServiceImpl(dsl);
        accountBalanceService = new CoinAccountBalancePOServiceImpl(dsl);
        accountUserService = new CoinAccountUserPOServiceImpl(dsl);
        sysBalanceService = new CoinSysAccountBalancePOServiceImpl(dsl);
        tradeService = new CoinTradePOServiceImpl(dsl);
    }

    @AfterAll
    public void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    public void testCoinBalanceInsertAndUpdate() {
        LocalDateTime t = LocalDateTime.now().withNano(0);
        assertTrue(balanceRepo.update(100L, t, 1L));
        assertEquals(balanceRepo.debitOrCreditIdToBalance(Set.of(1L)).get(1L), Long.valueOf(100L));
        assertTrue(balanceRepo.update(50L, t, 1L));
        assertEquals(balanceRepo.debitOrCreditIdToBalance(Set.of(1L)).get(1L), Long.valueOf(150L));
    }

    @Test
    public void testCoinBookAndTradeBusi() {
        LocalDateTime t = LocalDateTime.now().withNano(0);
        Long tradeId = bookRepo.add(10L, 1L, 2L, t);
        assertNotNull(tradeId);
        assertTrue(tradeId > 0);
        assertTrue(tradeBusiRepo.add(t, 500L, tradeId));
    }

    @Test
    public void testCoinAccountCreateAndQueries() {
        Long accId = accountService.createAccount(AccountType.USER);
        assertNotNull(accId);
        assertTrue(accId > 0);
        assertEquals(accountService.accountIdToAccountType(Set.of(accId)).get(accId), AccountType.USER);
        assertTrue(accountService.accountTypeToAccountId(Set.of(AccountType.USER.getIndex())).get(AccountType.USER.getIndex()).contains(accId));
    }

    @Test
    public void testAccountBalanceSetAndAdd() {
        assertTrue(accountBalanceService.set(9001L, 100));
        assertEquals(accountBalanceService.accountIdCoinAmount(Set.of(9001L)).get(9001L), Integer.valueOf(100));
        assertTrue(accountBalanceService.set(9001L, 200));
        assertEquals(accountBalanceService.accountIdCoinAmount(Set.of(9001L)).get(9001L), Integer.valueOf(200));
        assertTrue(accountBalanceService.add(9001L, 50));
        assertEquals(accountBalanceService.accountIdCoinAmount(Set.of(9001L)).get(9001L), Integer.valueOf(250));
    }

    @Test
    public void testAccountUserSet() {
        assertTrue(accountUserService.set(8801L, 7701L));
        assertTrue(accountUserService.userIdToAccountId(Set.of(7701L)).get(7701L).contains(8801L));
        assertFalseSet(accountUserService.set(8801L, 7701L));
    }

    @Test
    public void testSysAccountBalanceAdd() {
        dsl.execute("insert into coin_sys_account_balance (account_id, coin_amount, change_time, update_time, create_time) values (9901, 100, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        assertTrue(sysBalanceService.add(9901L, 20));
        assertEquals(sysBalanceService.accountIdCoinAmount(Set.of(9901L)).get(9901L), Integer.valueOf(120));
    }

    @Test
    public void testAddTrade() {
        Integer tradeId = tradeService.addTrade(1L, 2L, 88, "test");
        assertNotNull(tradeId);
        assertTrue(tradeId > 0);
    }

    private void assertFalseSet(boolean value) {
        assertTrue(!value, "重复设置账户用户关系应返回 false");
    }
}
