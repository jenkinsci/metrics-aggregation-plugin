package io.jenkins.plugins.metrics.view;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.model.Run;
import java.util.Collection;
import java.util.List;
import jenkins.model.Tab;
import jenkins.model.TransientActionFactory;

/**
 * Adds the trends tab to the run page.
 *
 * @author Ullrich Hafner
 */
@Extension(ordinal = -50)
public class TrendsRunTabFactory extends TransientActionFactory<Run<?, ?>> {
    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Class<Run<?, ?>> type() {
        return (Class) Run.class;
    }

    @NonNull
    @Override
    public Collection<? extends Tab> createFor(@NonNull final Run<?, ?> target) {
        return List.of(new TrendsRunTab(target));
    }
}
