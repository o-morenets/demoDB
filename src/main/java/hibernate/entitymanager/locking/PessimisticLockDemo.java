package hibernate.entitymanager.locking;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import hibernate.entitymanager.locking.entity.Account;
import jakarta.persistence.LockModeType;

/**
 * Pessimistic locking demo.
 * <p>
 * Two threads work with the SAME account at the same time.
 * <p>
 * Pessimistic locking locks the row in the DB ({@code SELECT ... FOR NO KEY UPDATE}) until the transaction
 * is committed. The second thread is BLOCKED by the DB until the first one releases the lock, so it always
 * reads the fresh value and both updates are applied.
 */
public class PessimisticLockDemo {

    private static final long LOCK_HOLD_MILLIS = 500;
    private static final long TIMEOUT_SECONDS = 30;

    public static void main(String[] args) throws InterruptedException {

        Long accountId = Accounts.prepareAccount(100.0);

        System.out.println("=== PESSIMISTIC LOCKING DEMO ===");
        System.out.println("Account #" + accountId + " created, balance = 100.0");
        System.out.println("Thread-1 adds 50.0, Thread-2 adds 50.0 - both work with the same row\n");

        // Thread-1 has taken the lock (so the order of the threads is always the same)
        CountDownLatch thread1HasLock = new CountDownLatch(1);

        // Thread-2 is inside its transaction and is about to lock the row
        CountDownLatch secondThreadIsWaiting = new CountDownLatch(1);

        Thread thread1 = new Thread(() -> {
            try {
                LockingEntityManagerUtils.doInEntityManagerLocking(em -> {

                    // SELECT ... FOR NO KEY UPDATE - the row is locked until the transaction is committed
                    Account account = em.find(Account.class, accountId, LockModeType.PESSIMISTIC_WRITE);

                    System.out.println("[Thread-1] acquired the PESSIMISTIC_WRITE lock (SELECT ... FOR NO KEY UPDATE)");
                    thread1HasLock.countDown();

                    // hold the lock, so Thread-2 has to wait for it
                    await(secondThreadIsWaiting, "Thread-2 to block on the locked row");
                    sleep(LOCK_HOLD_MILLIS);

                    double newBalance = account.getBalance() + 50;
                    System.out.println("[Thread-1] read balance = " + account.getBalance() + " -> sets it to " + newBalance);
                    account.setBalance(newBalance);
                    return null;
                });

                System.out.println("[Thread-1] committed, the lock is released");
            } catch (RuntimeException e) {
                System.out.println("[Thread-1] FAILED: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            } finally {
                thread1HasLock.countDown();
            }
        }, "Thread-1");

        Thread thread2 = new Thread(() -> {
            try {
                // wait until Thread-1 has taken the lock
                await(thread1HasLock, "Thread-1 to acquire the lock");

                LockingEntityManagerUtils.doInEntityManagerLocking(em -> {

                    // the transaction is started, the next statement is going to lock the row
                    secondThreadIsWaiting.countDown();

                    long lockRequestTime = System.currentTimeMillis();
                    Account account = em.find(Account.class, accountId, LockModeType.PESSIMISTIC_WRITE);
                    long waitedMs = System.currentTimeMillis() - lockRequestTime;

                    double newBalance = account.getBalance() + 50;
                    System.out.println("[Thread-2] acquired the PESSIMISTIC_WRITE lock after waiting "
                            + waitedMs + " ms (it was blocked by Thread-1)");
                    System.out.println("[Thread-2] read balance = " + account.getBalance() + " -> sets it to " + newBalance);
                    account.setBalance(newBalance);
                    return null;
                });

                System.out.println("[Thread-2] committed");
            } catch (RuntimeException e) {
                System.out.println("[Thread-2] FAILED: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            }
        }, "Thread-2");

        thread1.start();
        thread2.start();

        thread1.join();
        thread2.join();

        Account result = Accounts.loadAccount(accountId);

        System.out.println("\n=== RESULT ===");
        System.out.println("Final balance = " + result.getBalance());
        System.out.println("Thread-2 was blocked by the DB until Thread-1 released the lock,");
        System.out.println("=> no lost update: both updates are applied, the balance is 200.0");

        LockingEntityManagerUtils.closeFactory();
    }

    private static void await(CountDownLatch latch, String what) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timeout while waiting for " + what);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }
}
