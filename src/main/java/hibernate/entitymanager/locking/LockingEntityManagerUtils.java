package hibernate.entitymanager.locking;

import java.util.function.Function;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

/**
 * Helper for the locking demos.
 * <p>
 * Unlike the plain {@link hibernate.entitymanager.EntityManagerUtils}, this helper:
 * - returns a result of the transactional block (we need the loaded entity back);
 * - rolls back only if the transaction is still active (the commit itself can fail with
 *   an OptimisticLockException, and the transaction is already finished in that case).
 */
public class LockingEntityManagerUtils {

    private static final EntityManagerFactory emfLocking = Persistence.createEntityManagerFactory("locking_unit");

    public static <T> T doInEntityManagerLocking(Function<EntityManager, T> entityManagerFunction) {
        EntityManager em = emfLocking.createEntityManager();
        try {
            em.getTransaction().begin();
            T result = entityManagerFunction.apply(em);
            em.getTransaction().commit();
            return result;
        } catch (RuntimeException e) {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            throw e;
        } finally {
            em.close();
        }
    }

    public static void closeFactory() {
        emfLocking.close();
    }
}
