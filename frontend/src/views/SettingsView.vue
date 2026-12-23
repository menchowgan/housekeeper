<script setup lang="ts">
import ModelSettingsForm from '../components/ModelSettingsForm.vue'
import PageHeader from '../components/PageHeader.vue'
import { t } from '../i18n'
</script>
<template>
  <PageHeader :subtitle="t('仅当前账号可用')" />
  <section class="card section" style="max-width: 650px">
    <ModelSettingsForm />
  </section>
</template>
