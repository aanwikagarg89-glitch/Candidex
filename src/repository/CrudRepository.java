package repository;

import java.util.List;
import java.util.Optional;

/**
 * Generic repository contract demonstrating Java Generics (Type parameters T and ID).
 * Enforces compile-time type safety across domain repositories.
 */
public interface CrudRepository<T, ID> {

    void save(T entity);

    Optional<T> findById(ID id);

    List<T> findAll();

    boolean deleteById(ID id);
}
