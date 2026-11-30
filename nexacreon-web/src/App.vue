<script setup lang="ts">
import { RouterView } from 'vue-router'
import NxDialogHost from '@/components/ui/NxDialogHost.vue'
import NxLoading from '@/components/ui/NxLoading.vue'
</script>

<template>
  <RouterView />
  <NxDialogHost />
  <NxLoading />
</template>
