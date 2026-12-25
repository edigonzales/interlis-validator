package guru.interlis.validator.cli;

import guru.interlis.validation.InputRole;
import guru.interlis.validation.host.EffectiveValidationConfiguration;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import static guru.interlis.validator.cli.ActiveCoverage.PrimaryModelMismatch;

/** Delivery-wide rules. In isolated sessions the external snapshots are outside the delivery. */
final class BasketRules {
    final boolean separate;
    private final Set<String> mandatory, optional, banned, skipped, models;
    private final Set<String> seen = new HashSet<>();
    private final Set<String> delivered = new HashSet<>();

    BasketRules(EffectiveValidationConfiguration config, boolean isolate) {
        separate = isolate || config.values("separateModels").contains("true");
        models = new LinkedHashSet<>(config.values("models"));
        if (separate && models.isEmpty()) throw new IllegalArgumentException("separateModels requires models");
        mandatory = topics(config, "mandatoryBaskets");
        optional = topics(config, "optionalBaskets");
        banned = topics(config, "bannedBaskets");
        skipped = topics(config, "skippedBaskets");
        if (!optional.isEmpty() && !optional.contains("ANY") && banned.isEmpty() && !mandatory.contains("ANY"))
            banned.add("ANY");
        if (!mandatory.isEmpty() && !mandatory.contains("ANY") && optional.isEmpty() && !banned.contains("ANY"))
            optional.add("ANY");
    }

    private static Set<String> topics(EffectiveValidationConfiguration config, String key) {
        var names = new LinkedHashSet<String>();
        for (var list : config.values(key)) {
            for (var item : list.split(";", -1)) {
                var name = item.strip();
                if (!name.equals("ANY") && !name.matches("[A-Za-z][A-Za-z0-9_]*[.][A-Za-z][A-Za-z0-9_]*"))
                    throw new IllegalArgumentException("Invalid " + key + " topic: " + name);
                names.add(name);
            }
        }
        return names;
    }

    private static boolean matches(Set<String> names, String topic) {
        return names.contains("ANY") || names.contains(topic);
    }

    boolean include(InputRole role, String topic) {
        if (role == InputRole.PRIMARY && matches(skipped, topic)) return false;
        if (separate && role == InputRole.REFERENCE) return true;
        if (seen.add(topic)) {
            if (!matches(mandatory, topic) && !matches(optional, topic) && matches(banned, topic))
                throw new PrimaryModelMismatch("Banned basket " + topic);
            if (separate) {
                String model = topic.substring(0, topic.indexOf('.'));
                if (!models.contains(model)) throw new PrimaryModelMismatch("Unexpected primary basket " + topic);
                delivered.add(model);
            }
        }
        return true;
    }

    void verify() {
        for (var topic : mandatory)
            if (!topic.equals("ANY") && !seen.contains(topic))
                throw new PrimaryModelMismatch("Missing mandatory basket " + topic);
        if (separate) for (var model : models)
            if (!delivered.contains(model)) throw new PrimaryModelMismatch("Missing primary basket for " + model);
    }
}
