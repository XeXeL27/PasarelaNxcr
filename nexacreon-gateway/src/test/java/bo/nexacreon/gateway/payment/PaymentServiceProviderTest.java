package bo.nexacreon.gateway.payment;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

import org.junit.jupiter.api.Test;

import bo.nexacreon.gateway.merchant.Merchant;
import bo.nexacreon.gateway.merchant.MerchantRepository;
import bo.nexacreon.gateway.merchant.MerchantService;
import bo.nexacreon.gateway.merchant.SettlementMode;
import bo.nexacreon.gateway.notify.MerchantNotifier;
import bo.nexacreon.gateway.provider.PaymentProvider;
import bo.nexacreon.gateway.provider.ProviderException;

class PaymentServiceProviderTest {

    @Test
    void sinCodigoDeProveedorYConVariosProveedoresPideIndicarCual() {
        PaymentRepository repository = mock(PaymentRepository.class);
        MerchantService merchants = mock(MerchantService.class);
        Merchant merchant = mock(Merchant.class);
        when(merchant.getSettlementMode()).thenReturn(SettlementMode.COLLECTED);
        when(merchants.requireOperational("tienda")).thenReturn(merchant);
        PaymentService service = new PaymentService(repository, List.of(mock(PaymentProvider.class), mock(PaymentProvider.class)),
                merchants, mock(MerchantRepository.class), Clock.systemDefaultZone(), mock(MerchantNotifier.class));

        assertThatThrownBy(() -> service.createQrPayment("tienda", new PaymentService.CreateQrPayment(
                "ref-multi", new BigDecimal("10.00"), "BOB", "Pedido", null, null)))
                .isInstanceOf(ProviderException.class)
                .hasMessageContaining("Hay varios proveedores: indique cual");
    }
}
