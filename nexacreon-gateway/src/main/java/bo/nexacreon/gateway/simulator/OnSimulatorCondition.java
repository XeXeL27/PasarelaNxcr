package bo.nexacreon.gateway.simulator;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Se cumple si el simulador esta activo (ver SimulatorMode). */
class OnSimulatorCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return SimulatorMode.isActive(context.getEnvironment());
    }
}
