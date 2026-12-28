<template>
  <svg width="0" height="0" style="position: absolute; overflow: hidden" aria-hidden="true">
    <defs>
      <symbol id="i-star" viewBox="0 0 24 24">
        <path d="M12 2.6l2.7 6 6.5.6-5 4.4 1.5 6.4L12 16.6 6.3 20l1.5-6.4-5-4.4 6.5-.6z" fill="currentColor" />
      </symbol>
      <symbol id="i-star-line" viewBox="0 0 24 24">
        <path
          d="M12 3l2.6 5.9 6.4.6-4.8 4.3 1.4 6.3L12 16.8 6.4 20.1 7.8 13.8 3 9.5l6.4-.6z"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-spark" viewBox="0 0 24 24">
        <path
          d="M12 1.6c.8 5.5 3 7.7 8.5 8.5v1.8c-5.5.8-7.7 3-8.5 8.5h-1.8c-.8-5.5-3-7.7-8.5-8.5v-1.8c5.5-.8 7.7-3 8.5-8.5z"
          fill="currentColor"
        />
      </symbol>
      <symbol id="i-heart" viewBox="0 0 24 24">
        <path
          d="M12 20.6S3.4 15.4 3.4 9.2A4.7 4.7 0 0 1 12 6.3a4.7 4.7 0 0 1 8.6 2.9c0 6.2-8.6 11.4-8.6 11.4z"
          fill="currentColor"
        />
      </symbol>
      <symbol id="i-note" viewBox="0 0 24 24">
        <path
          d="M9.4 18.1a2.7 2.7 0 1 1-2.2-2.6V5.4l11.4-2.2v11.2a2.7 2.7 0 1 1-2.2-2.6V7.2L9.4 8.8z"
          fill="currentColor"
        />
      </symbol>
      <symbol id="i-flower" viewBox="0 0 24 24">
        <g fill="currentColor">
          <circle cx="12" cy="6" r="3.7" />
          <circle cx="17.8" cy="10.2" r="3.7" />
          <circle cx="15.6" cy="17" r="3.7" />
          <circle cx="8.4" cy="17" r="3.7" />
          <circle cx="6.2" cy="10.2" r="3.7" />
        </g>
        <circle cx="12" cy="12" r="3.1" fill="#fffdf7" />
      </symbol>
      <symbol id="i-arrow-r" viewBox="0 0 24 24">
        <path
          d="M4 12h15M13 6l6 6-6 6"
          fill="none"
          stroke="currentColor"
          stroke-width="2.6"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-arrow-l" viewBox="0 0 24 24">
        <path
          d="M20 12H5M11 6l-6 6 6 6"
          fill="none"
          stroke="currentColor"
          stroke-width="2.6"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-arrow-up" viewBox="0 0 24 24">
        <path
          d="M12 20V5M6 11l6-6 6 6"
          fill="none"
          stroke="currentColor"
          stroke-width="2.8"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-search" viewBox="0 0 24 24">
        <circle cx="10.5" cy="10.5" r="6.4" fill="none" stroke="currentColor" stroke-width="2.6" />
        <path d="M15.5 15.5L21 21" stroke="currentColor" stroke-width="2.9" stroke-linecap="round" />
      </symbol>
      <symbol id="i-upload" viewBox="0 0 24 24">
        <path
          d="M12 16V5M7.5 9.5L12 5l4.5 4.5M5 19h14"
          fill="none"
          stroke="currentColor"
          stroke-width="2.4"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-magic" viewBox="0 0 24 24">
        <path
          d="M4 20l10.5-10.5M13 4.5l1.2 2.8 2.8 1.2-2.8 1.2L13 12.5l-1.2-2.8L9 8.5l2.8-1.2zM19 13.5l.7 1.6 1.6.7-1.6.7L19 18l-.7-1.5-1.6-.7 1.6-.7z"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-copy" viewBox="0 0 24 24">
        <rect x="8" y="8" width="12" height="12" rx="3.2" fill="none" stroke="currentColor" stroke-width="2.2" />
        <path
          d="M16 8V6.2A2.2 2.2 0 0 0 13.8 4H6.2A2.2 2.2 0 0 0 4 6.2v7.6A2.2 2.2 0 0 0 6.2 16H8"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linecap="round"
        />
      </symbol>
      <symbol id="i-refresh" viewBox="0 0 24 24">
        <path
          d="M20 11a8 8 0 1 0-.7 4.6M20 4.5V11h-6.2"
          fill="none"
          stroke="currentColor"
          stroke-width="2.4"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-edit" viewBox="0 0 24 24">
        <path
          d="M4 20l1-4L16.5 4.5a2.1 2.1 0 0 1 3 3L8 19l-4 1zM14.5 6.5l3 3"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-lock" viewBox="0 0 24 24">
        <rect x="5" y="10" width="14" height="10" rx="3" fill="none" stroke="currentColor" stroke-width="2.2" />
        <path d="M8 10V7.6a4 4 0 0 1 8 0V10" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" />
      </symbol>
      <symbol id="i-user" viewBox="0 0 24 24">
        <circle cx="12" cy="8" r="4" fill="none" stroke="currentColor" stroke-width="2.2" />
        <path
          d="M4.5 20c1-3.6 4-5.4 7.5-5.4s6.5 1.8 7.5 5.4"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linecap="round"
        />
      </symbol>
      <symbol id="i-home" viewBox="0 0 24 24">
        <path
          d="M4 11l8-7 8 7v8.2a1 1 0 0 1-1 1h-4.4v-5.2H9.4v5.2H5a1 1 0 0 1-1-1z"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-info" viewBox="0 0 24 24">
        <circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" stroke-width="2.2" />
        <path d="M12 11v5.6" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" />
        <circle cx="12" cy="7.6" r="1.4" fill="currentColor" />
      </symbol>
      <symbol id="i-check" viewBox="0 0 24 24">
        <path
          d="M5 12.5l4.5 4.5L19 7"
          fill="none"
          stroke="currentColor"
          stroke-width="3"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-close" viewBox="0 0 24 24">
        <path d="M6 6l12 12M18 6L6 18" stroke="currentColor" stroke-width="2.8" stroke-linecap="round" />
      </symbol>
      <symbol id="i-trash" viewBox="0 0 24 24">
        <path
          d="M4.5 7h15M9.5 7V5h5v2M6.5 7l.8 12.2a1 1 0 0 0 1 .8h7.4a1 1 0 0 0 1-.8L18.5 7M10 11v5.5M14 11v5.5"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-eye" viewBox="0 0 24 24">
        <path
          d="M2.5 12s3.5-6 9.5-6 9.5 6 9.5 6-3.5 6-9.5 6-9.5-6-9.5-6z"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
        />
        <circle cx="12" cy="12" r="2.6" fill="none" stroke="currentColor" stroke-width="2.2" />
      </symbol>
      <symbol id="i-globe" viewBox="0 0 24 24">
        <circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" stroke-width="2.2" />
        <path
          d="M3 12h18M12 3c2.6 2.6 3.8 5.6 3.8 9s-1.2 6.4-3.8 9c-2.6-2.6-3.8-5.6-3.8-9S9.4 5.6 12 3z"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
        />
      </symbol>
      <symbol id="i-rocket" viewBox="0 0 24 24">
        <path
          d="M14 4c3 0 6 3 6 6l-4.2 4.2-2-2L14 4zM13.8 12.2l-2-2L7 11l-2-2 4.3-1.5M11.8 14.2L11 19l-2-2 1.5-4.3M6 15l3 3M4.5 19.5L7 17"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-code" viewBox="0 0 24 24">
        <path
          d="M8.5 6L3 12l5.5 6M15.5 6L21 12l-5.5 6M13.5 4l-3 16"
          fill="none"
          stroke="currentColor"
          stroke-width="2.4"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
      <symbol id="i-clock" viewBox="0 0 24 24">
        <circle cx="12" cy="12" r="8.6" fill="none" stroke="currentColor" stroke-width="2.2" />
        <path d="M12 7.5V12l3 2" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" />
      </symbol>
      <symbol id="i-grid" viewBox="0 0 24 24">
        <rect x="4" y="4" width="7" height="7" rx="2.2" fill="none" stroke="currentColor" stroke-width="2.2" />
        <rect x="13" y="4" width="7" height="7" rx="2.2" fill="none" stroke="currentColor" stroke-width="2.2" />
        <rect x="4" y="13" width="7" height="7" rx="2.2" fill="none" stroke="currentColor" stroke-width="2.2" />
        <rect x="13" y="13" width="7" height="7" rx="2.2" fill="none" stroke="currentColor" stroke-width="2.2" />
      </symbol>
      <symbol id="i-plus" viewBox="0 0 24 24">
        <path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="2.8" stroke-linecap="round" />
      </symbol>
      <symbol id="i-palette" viewBox="0 0 24 24">
        <path
          d="M12 3a9 9 0 1 0 0 18c1.5 0 2-1 2-1.8 0-1.7-1.2-1.9-1.2-3 0-.8.7-1.4 1.6-1.4h2A5 5 0 0 0 21 10c0-4-4-7-9-7z"
          fill="none"
          stroke="currentColor"
          stroke-width="2.1"
        />
        <circle cx="7.6" cy="11" r="1.3" fill="currentColor" />
        <circle cx="10.4" cy="7.4" r="1.3" fill="currentColor" />
        <circle cx="15" cy="7.6" r="1.3" fill="currentColor" />
      </symbol>
      <symbol id="i-msg" viewBox="0 0 24 24">
        <path
          d="M4 6.5A2.5 2.5 0 0 1 6.5 4h11A2.5 2.5 0 0 1 20 6.5v7a2.5 2.5 0 0 1-2.5 2.5H10l-4.4 3.4c-.6.5-1.6.1-1.6-.7z"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linejoin="round"
        />
        <circle cx="9" cy="10" r="1.1" fill="currentColor" />
        <circle cx="12.5" cy="10" r="1.1" fill="currentColor" />
        <circle cx="16" cy="10" r="1.1" fill="currentColor" />
      </symbol>
      <symbol id="i-star-face" viewBox="0 0 24 24">
        <path d="M12 2.4l2.8 6.2 6.7.6-5 4.5 1.5 6.6L12 16.9 6 20.3l1.5-6.6-5-4.5 6.7-.6z" fill="currentColor" />
      </symbol>
      <symbol id="i-download" viewBox="0 0 24 24">
        <path
          d="M12 4v11M7.5 11.2 12 15.7l4.5-4.5M5 19.5h14"
          fill="none"
          stroke="currentColor"
          stroke-width="2.4"
          stroke-linecap="round"
          stroke-linejoin="round"
        />
      </symbol>
    </defs>
  </svg>
</template>
