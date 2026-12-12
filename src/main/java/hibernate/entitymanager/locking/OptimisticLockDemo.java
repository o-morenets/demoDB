package hibernate.entitymanager.locking;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import hibernate.entitymanager.locking.entity.Account;
import jakarta.persistence.OptimisticLockException;
import org.hibernate.StaleObjectStateException;

/**
 * Optimistic locking demo.
 * <p>
 * Two threads read the SAME account, then try to update it at the same time.
 * <p>
 * Optimistic locking does not lock anything in the DB: the {@code @Version} column is added to the WHERE clause
 * of the UPDATE statement, so the second thread updates 0 rows and Hibernate throws an
 * {@link OptimisticLockException}. The "lost update" is prevented, but the second thread has to repeat its work.
 */
public class OptimisticLockDemo {

    private static final long TIMEOUT_SECONDS = 30;

    public static void main(String[] args) throws InterruptedException {

        Long accountId = Accounts.prepareAccount(100.0);

        System.out.println("=== OPTIMISTIC LOCKING DEMO ===");
        System.out.println("Account #" + accountId + " created, balance = 100.0, version = 0");
        System.out.println("Thread-1 adds 50.0, Thread-2 adds 100.0 - both start from the same version\n");

        // both threads must read the account before anybody commits
        CountDownLatch bothRead = new CountDownLatch(2);

        // Thread-2 commits only after Thread-1 has committed, so the conflict is deterministic
        CountDownLatch firstCommitted = new CountDownLatch(1);

        Thread thread1 = new Thread(() -> {
            try {
                LockingEntityManagerUtils.doInEntityManagerLocking(em -> {
                    Account account = em.find(Account.class, accountId);

                    System.out.println("[Thread-1] read balance = " + account.getBalance()
                            + ", version = " + account.getVersion());
                    bothRead.countDown();
                    await(bothRead, "Thread-2 to read the account"); // wait until Thread-2 has read the same version

                    account.setBalance(account.getBalance() + 50);
                    return null;
                });

                System.out.println("[Thread-1] committed successfully: balance = 150.0, version = 1");
            } catch (RuntimeException e) {
                System.out.println("[Thread-1] FAILED: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            } finally {
                firstCommitted.countDown();
            }
        }, "Thread-1");

        Thread thread2 = new Thread(() -> {
            try {
                LockingEntityManagerUtils.doInEntityManagerLocking(em -> {
                    Account account = em.find(Account.class, accountId);

                    System.out.println("[Thread-2] read balance = " + account.getBalance()
                            + ", version = " + account.getVersion());
                    bothRead.countDown();
                    await(bothRead, "Thread-1 to read the account");  // wait until Thread-1 has read the same version
                    await(firstCommitted, "Thread-1 to commit"); // wait until Thread-1 has committed its update

                    account.setBalance(account.getBalance() + 100);
                    return null;
                });

                System.out.println("[Thread-2] committed successfully: balance = 200.0, version = 2");
            } catch (RuntimeException e) {
                Throwable optimisticLockError = findOptimisticLockError(e);

                if (optimisticLockError != null) {
                    System.out.println("[Thread-2] FAILED with " + optimisticLockError.getClass().getSimpleName()
                            + ": " + optimisticLockError.getMessage());
                    System.out.println("[Thread-2] exception chain: " + chainOf(e));
                    System.out.println("[Thread-2] the account was changed by Thread-1, so the UPDATE matched 0 rows");
                    System.out.println("[Thread-2] the transaction was rolled back, the client has to repeat the operation");
                } else {
                    System.out.println("[Thread-2] FAILED with " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }
        }, "Thread-2");

        thread1.start();
        thread2.start();

        thread1.join();
        thread2.join();

        Account result = Accounts.loadAccount(accountId);

        System.out.println("\n=== RESULT ===");
        System.out.println("Final balance = " + result.getBalance() + ", version = " + result.getVersion());
        System.out.println("Thread-1 (+50) won, Thread-2 (+100) was rejected by the optimistic lock");
        System.out.println("=> no lost update: the balance is 150.0, not 200.0");

        LockingEntityManagerUtils.closeFactory();
    }

    /**
     * Hibernate detects the concurrent modification while it flushes the entity, but it throws the error
     * during the commit, so the real cause is wrapped into a {@link jakarta.persistence.RollbackException}.
     * That is why we have to look through the whole chain of causes.
     */
    private static Throwable findOptimisticLockError(Throwable e) {
        Throwable current = e;

        while (current != null) {
            if (current instanceof OptimisticLockException || current instanceof StaleObjectStateException) {
                return current;
            }
            current = current.getCause();
        }

        return null;
    }

    private static String chainOf(Throwable e) {
        StringBuilder chain = new StringBuilder();

        for (Throwable current = e; current != null; current = current.getCause()) {
            chain.append(current.getClass().getSimpleName());
            if (current.getCause() != null) {
                chain.append(" -> ");
            }
        }

        return chain.toString();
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
}
