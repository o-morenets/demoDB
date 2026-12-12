package hibernate.entitymanager.locking;

import hibernate.entitymanager.locking.entity.Account;

/**
 * Small helper for the locking demos: prepares the data and reads the final state.
 */
public class Accounts {

    /**
     * Removes all accounts and creates a single fresh one with the given balance.
     *
     * @return id of the created account
     */
    public static Long prepareAccount(double initialBalance) {
        return LockingEntityManagerUtils.doInEntityManagerLocking(em -> {
            em.createQuery("delete from Account").executeUpdate();

            Account account = new Account("DEPOSIT", initialBalance);
            em.persist(account);
            em.flush(); // to get the generated id before the transaction is committed

            return account.getId();
        });
    }

    /**
     * Reads the account in a separate transaction (a fresh EntityManager).
     */
    public static Account loadAccount(Long id) {
        return LockingEntityManagerUtils.doInEntityManagerLocking(em -> em.find(Account.class, id));
    }
}
