package archfixtures.beispiel.internal.adapter.persistenz;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.util.UUID;

@Entity
public class EntityOhneMandant {

  @Id private UUID id;
}
