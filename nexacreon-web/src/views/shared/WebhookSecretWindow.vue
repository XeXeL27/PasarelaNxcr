<script setup lang="ts">
// Muestra el secreto de firma de los avisos recien generado. Es la unica vez que se ve completo.
// Incluye como verificar la firma desde el sistema del comercio.
import { ref, watch } from 'vue'
import { Check, Copy, KeyRound } from 'lucide-vue-next'
import NxWindow from '@/components/ui/NxWindow.vue'
import NxButton from '@/components/ui/NxButton.vue'
import NxAlert from '@/components/ui/NxAlert.vue'
import NxTabs from '@/components/ui/NxTabs.vue'

const props = defineProps<{ open: boolean; secret: string | null; merchantName?: string }>()
const emit = defineEmits<{ close: [] }>()
const copied = ref(false)
const lang = ref('node')

watch(
  () => props.open,
  () => (copied.value = false),
)

async function copy() {
  if (!props.secret) return
  try {
    await navigator.clipboard.writeText(props.secret)
    copied.value = true
  } catch {
    ;(document.getElementById('nx-webhook-secret') as HTMLInputElement | null)?.select()
  }
}

const examples: Record<string, string> = {
  node: `// Express: usar el cuerpo CRUDO (sin parsear) para calcular la firma
const crypto = require('crypto')
app.post('/nexacreon/avisos', express.raw({ type: 'application/json' }), (req, res) => {
  const ts = req.get('X-Nexacreon-Timestamp')
  const firma = req.get('X-Nexacreon-Signature')
  const esperada = 'v1=' + crypto.createHmac('sha256', process.env.NEXACREON_WEBHOOK_SECRET)
    .update(ts + '.' + req.body.toString('utf8')).digest('hex')
  const reciente = Math.abs(Date.now() / 1000 - Number(ts)) < 300
  if (!reciente || firma.length !== esperada.length ||
      !crypto.timingSafeEqual(Buffer.from(firma), Buffer.from(esperada))) return res.sendStatus(401)
  const aviso = JSON.parse(req.body)
  // aviso.id es unico: si ya lo procesaste, responde 200 y no hagas nada
  if (aviso.event === 'payment.paid') { /* marcar la orden aviso.data.externalReference como pagada */ }
  res.sendStatus(200)
})`,
  python: `# Flask
import hmac, hashlib, time, json, os
@app.post('/nexacreon/avisos')
def aviso():
    ts = request.headers['X-Nexacreon-Timestamp']
    firma = request.headers['X-Nexacreon-Signature']
    cuerpo = request.get_data(as_text=True)   # cuerpo crudo
    esperada = 'v1=' + hmac.new(os.environ['NEXACREON_WEBHOOK_SECRET'].encode(),
                                f'{ts}.{cuerpo}'.encode(), hashlib.sha256).hexdigest()
    if abs(time.time() - int(ts)) > 300 or not hmac.compare_digest(firma, esperada):
        return '', 401
    aviso = json.loads(cuerpo)
    # aviso['id'] es unico: si ya lo procesaste, responde 200 y no hagas nada
    if aviso['event'] == 'payment.paid':
        pass  # marcar la orden aviso['data']['externalReference'] como pagada
    return '', 200`,
  php: `<?php
$ts = $_SERVER['HTTP_X_NEXACREON_TIMESTAMP'];
$firma = $_SERVER['HTTP_X_NEXACREON_SIGNATURE'];
$cuerpo = file_get_contents('php://input');   // cuerpo crudo
$esperada = 'v1=' . hash_hmac('sha256', $ts . '.' . $cuerpo, getenv('NEXACREON_WEBHOOK_SECRET'));
if (abs(time() - (int)$ts) > 300 || !hash_equals($esperada, $firma)) { http_response_code(401); exit; }
$aviso = json_decode($cuerpo, true);
// $aviso['id'] es unico: si ya lo procesaste, responde 200 y no hagas nada
if ($aviso['event'] === 'payment.paid') { /* marcar la orden $aviso['data']['externalReference'] como pagada */ }
http_response_code(200);`,
}

const tabs = [
  { key: 'node', label: 'Node.js' },
  { key: 'python', label: 'Python' },
  { key: 'php', label: 'PHP' },
]
</script>

<template>
  <NxWindow :open="open" title="Secreto de firma de los avisos" :subtitle="merchantName" :icon="KeyRound" :width="680" persistent @close="emit('close')">
    <div class="contenido">
      <NxAlert tone="aviso" title="Copielo ahora">
        Por seguridad no se guarda a la vista: despues de cerrar esta ventana ya no se puede volver a ver. Si se pierde, genere otro.
      </NxAlert>
      <label class="etiqueta" for="nx-webhook-secret">Secreto (guardelo en el sistema del comercio, nunca en el codigo publico)</label>
      <div class="clave panel-hundido">
        <input id="nx-webhook-secret" class="mono" readonly :value="secret ?? ''" @focus="($event.target as HTMLInputElement).select()" />
        <NxButton :tone="copied ? 'verde' : 'celeste'" size="chico" :icon="copied ? Check : Copy" @click="copy">
          {{ copied ? 'Copiado' : 'Copiar' }}
        </NxButton>
      </div>
      <p class="etiqueta">Como verificar cada aviso en el sistema del comercio</p>
      <ul class="pasos">
        <li>Recalcular <span class="mono">v1=HMAC-SHA256(secreto, timestamp + "." + cuerpo)</span> y compararlo con <span class="mono">X-Nexacreon-Signature</span>.</li>
        <li>Rechazar avisos con <span class="mono">X-Nexacreon-Timestamp</span> de hace mas de 5 minutos.</li>
        <li>Responder 2xx rapido. El mismo aviso puede llegar mas de una vez: usar su <span class="mono">id</span> para no procesarlo dos veces.</li>
      </ul>
      <NxTabs v-model="lang" :tabs="tabs" />
      <pre class="panel-hundido mono ejemplo">{{ examples[lang] }}</pre>
    </div>
    <template #footer>
      <NxButton tone="primario" @click="emit('close')">Ya lo guarde</NxButton>
    </template>
  </NxWindow>
</template>

<style scoped>
.contenido {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.etiqueta {
  font: 600 12.5px/1.3 var(--fuente);
  color: var(--tenue);
}

.clave {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 8px 8px 12px;
  margin-bottom: 6px;
}

.clave input {
  flex: 1;
  min-width: 0;
  border: 0;
  background: transparent;
  outline: none;
  color: var(--tinta);
  font-weight: 600;
}

.pasos {
  margin: 0;
  padding-left: 18px;
  color: var(--texto);
  font-size: 13px;
  line-height: 1.55;
}

.pasos .mono {
  font-size: 12px;
  overflow-wrap: anywhere;
}

.ejemplo {
  margin: 0;
  padding: 12px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font-size: 12px;
  line-height: 1.5;
  max-height: 300px;
  overflow: auto;
}
</style>
