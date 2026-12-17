package hibernate.entitymanager;

import java.util.function.Consumer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

public class EntityManagerUtils {

    public static void doInEntityManager(EntityManagerFactory factory, Consumer<EntityManager> entityManagerConsumer) {
        EntityManager em = factory.createEntityManager();
        try (em) {
            em.getTransaction().begin();
            entityManagerConsumer.accept(em);
            em.getTransaction().commit();
        } catch (Exception e) {
            if (em.getTransaction().isActive()) {
                try {
                    em.getTransaction().rollback();
                } catch (Exception ex) {
                    e.addSuppressed(ex);
                }
            }
            throw e;
        } finally {
            em.close();
        }
	}
}
