package com.lifepilot.core.account.internal;

import com.lifepilot.core.account.internal.RetentionProperties.Rule;
import com.lifepilot.core.userdata.PersonalData;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/** All types of personal data, from every module. */
@Component
class PersonalDataRegistry {

    private final List<PersonalData> all;
    private final RetentionProperties retention;

    PersonalDataRegistry(List<PersonalData> all, RetentionProperties retention) {
        this.all = all.stream().sorted(Comparator.comparing(PersonalData::name)).toList();
        this.retention = retention;
        for (var data : all) {
            if (retention.rule(data.name()) == null) {
                throw new IllegalStateException(
                        "lifepilot.retention.rules needs a rule for " + data.name());
            }
        }
    }

    List<PersonalData> all() {
        return all;
    }

    List<PersonalData> forPurpose(String purpose) {
        return all.stream().filter(data -> data.purpose().equals(purpose)).toList();
    }

    /** Types that leave the product at once, with or without a locked copy. */
    List<String> erasedNames() {
        return names(rule -> rule != Rule.EXPIRE);
    }

    List<String> keptNames() {
        return names(rule -> rule != Rule.ERASE);
    }

    private List<String> names(Predicate<Rule> wanted) {
        return all.stream()
                .map(PersonalData::name)
                .filter(name -> wanted.test(retention.rule(name)))
                .toList();
    }

    Map<String, Object> export(UUID userId) {
        var sections = new LinkedHashMap<String, Object>();
        all.forEach(data -> sections.put(data.name(), data.export(userId)));
        return sections;
    }
}
