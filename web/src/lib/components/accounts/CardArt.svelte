<script lang="ts">
  import { CARD_LOOK_ART, type CardLook } from "../../accounts/cardLook";

  type Props = {
    look: CardLook;
    name: string;
    digits: string | null;
    bankCode: string | null;
    isCard: boolean;
    /** Small tiles drop the chip so it never covers the digits. */
    compact?: boolean;
  };

  let { look, name, digits, bankCode, isCard, compact = false }: Props = $props();

  /** Contour strokes from the phone's `art_card_*_contours.xml` (220 x 350 viewport). */
  const CONTOURS: Readonly<Record<CardLook, { d: string; width: number; alpha: number }>> = {
    ink: {
      d: "M-20,0 C24,47 4,91 34,137 C62,180 25,228 53,274 C73,309 59,329 74,360 M18,-10 C62,40 42,86 72,132 C100,176 64,222 91,270 C110,305 96,329 111,360 M58,-10 C101,40 82,86 111,132 C140,176 102,222 130,270 C149,305 135,329 150,360 M98,-10 C141,40 122,86 151,132 C180,176 143,222 170,270 C189,305 175,329 190,360 M138,-10 C181,40 162,86 191,132 C220,176 183,222 210,270 C229,305 215,329 230,360",
      width: 0.8,
      alpha: 0.28,
    },
    plum: {
      d: "M110,18 C181,18 224,54 224,112 C224,177 173,203 116,213 C61,224 13,250 13,305 C13,352 55,374 105,374 M110,37 C166,37 204,65 204,111 C204,164 159,187 112,197 C48,211 34,251 34,300 C34,332 61,354 104,354 M110,57 C151,57 184,78 184,111 C184,151 146,171 107,182 C64,194 55,248 55,296 C55,319 71,335 104,335 M110,77 C140,77 164,90 164,112 C164,138 132,157 102,168 C81,177 76,242 76,294 C76,307 85,316 104,316",
      width: 0.8,
      alpha: 0.24,
    },
    ember: {
      d: "M38,65 C57,36 152,32 178,67 C204,102 179,154 139,168 C97,182 48,162 31,196 C12,235 50,282 95,274 C140,266 189,241 208,278 C222,306 192,336 157,345 M49,77 C67,55 141,52 162,78 C183,105 165,143 133,154 C96,167 57,154 43,190 C29,225 60,263 96,257 C137,250 180,225 197,282 M61,89 C77,73 131,71 147,90 C163,111 151,133 126,143 C94,156 67,146 55,185 C44,214 70,243 98,239 C132,233 169,213 185,283 M74,101 C88,91 121,90 132,103 C144,119 137,126 119,133 C95,142 76,140 68,180 C61,205 79,224 100,221 C128,216 159,200 173,284",
      width: 0.8,
      alpha: 0.25,
    },
    teal: {
      d: "M-20,20 L240,280 M-30,55 L205,310 M-25,100 L170,340 M10,-20 L245,215 M-20,152 L120,350 M35,-20 L255,200 M84,-30 L260,150 M-30,210 L90,350 M130,-25 L260,105 M-30,270 L40,350 M-10,340 L240,70 M-20,300 L205,45 M-25,250 L170,5 M10,370 L245,130 M-20,198 L120,-10 M35,370 L255,145 M84,375 L260,195 M-30,140 L90,-10 M130,375 L260,240",
      width: 0.7,
      alpha: 0.2,
    },
  };

  const art = $derived(CARD_LOOK_ART[look]);
  const contour = $derived(CONTOURS[look]);
  const glow: string = $derived(
    `radial-gradient(circle at ${art.glowX * 100}% ${art.glowY * 100}%, rgba(255, 255, 255, 0.2), rgba(255, 255, 255, 0) 65%)`,
  );
  const footDigits: string = $derived(digits ? `•••• ${digits}` : "");
  const label: string = $derived(digits ? `${name}, ending ${digits}` : name);
</script>

<div
  class="art"
  style:background-color={art.color}
  style:background-image={glow}
  data-look={look}
  role="img"
  aria-label={label}
>
  <svg class="contours" viewBox="0 0 220 350" preserveAspectRatio="xMidYMid slice">
    <path
      d={contour.d}
      fill="none"
      stroke="#ffffff"
      stroke-opacity={contour.alpha}
      stroke-width={contour.width}
      stroke-linecap="round"
    />
  </svg>
  <div class="top">
    <span class="name">{name}</span>
  </div>
  {#if isCard && !compact}<span class="chip"></span>{/if}
  <div class="foot">
    <span class="digits tabular">{footDigits}</span>
    <span class="bank">{bankCode ?? ""}</span>
  </div>
</div>

<style>
  .art {
    position: relative;
    display: flex;
    flex-direction: column;
    justify-content: space-between;
    width: 100%;
    height: 100%;
    min-height: 0;
    overflow: hidden;
    border-radius: var(--radius-md);
    color: #ffffff;
    font: var(--v3-type-label-s);
    box-sizing: border-box;
    padding: var(--space-12);
    isolation: isolate;
  }

  .contours {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    z-index: -1;
  }

  .top,
  .foot {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-8);
    min-width: 0;
  }

  .name {
    font: var(--v3-type-label-m);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    min-width: 0;
  }

  .chip {
    position: absolute;
    left: var(--space-12);
    top: 46%;
    width: 30px;
    height: 22px;
    border-radius: 5px;
    background: linear-gradient(135deg, #f7d99e, #b98a3e);
    opacity: 0.9;
  }

  .digits,
  .bank {
    opacity: 0.85;
    white-space: nowrap;
  }
</style>
