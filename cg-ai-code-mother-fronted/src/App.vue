<script setup lang="ts">
import BasicLayout from '@/layouts/BasicLayout.vue'
import AppSprite from '@/components/AppSprite.vue'

const theme = {
  token: {
    colorPrimary: '#F7A93B',
    colorInfo: '#F7A93B',
    colorSuccess: '#67B36B',
    colorWarning: '#F5A83A',
    colorError: '#F0728F',
    colorLink: '#C57213',
    colorLinkHover: '#E28A1F',
    colorText: '#5B3A18',
    colorTextSecondary: '#7A5A35',
    colorTextTertiary: '#A08560',
    colorTextQuaternary: '#C4AD8A',
    colorBorder: '#EFD9AE',
    colorBorderSecondary: '#F6E7C8',
    colorSplit: '#F3E3C4',
    colorBgLayout: '#FFF8E4',
    colorBgContainer: '#FFFDF7',
    colorBgElevated: '#FFFDF7',
    colorFillAlter: '#FFF5DC',
    colorFillSecondary: '#FAEFD8',
    colorFillTertiary: '#FBF3E0',
    colorFillQuaternary: '#FDF8EC',
    borderRadius: 14,
    borderRadiusLG: 20,
    controlHeight: 40,
    fontFamily:
      "'Baloo 2', 'PingFang SC', 'HarmonyOS Sans SC', 'Microsoft YaHei', 'Segoe UI', system-ui, -apple-system, sans-serif",
    boxShadowSecondary: '0 10px 30px rgba(160, 110, 35, 0.16)',
  },
}
</script>

<template>
  <a-config-provider :theme="theme">
    <AppSprite />
    <BasicLayout />
  </a-config-provider>
</template>
