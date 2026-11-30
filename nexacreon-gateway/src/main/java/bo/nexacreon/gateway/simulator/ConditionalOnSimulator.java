package bo.nexacreon.gateway.simulator;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.context.annotation.Conditional;

/**
 * Marca los componentes que solo existen con el simulador de cobros activo
 * (nexacreon.bank.environment=SIMULATOR; el ambiente es obligatorio y no tiene valor por defecto).
 * Con el banco real (TEST o PROD) ninguno de ellos se crea: no hay rutas /sim ni banco simulado.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Conditional(OnSimulatorCondition.class)
public @interface ConditionalOnSimulator {
}
