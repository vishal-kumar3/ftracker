/** Same four looks and fallback as the phone's `CardLook` (feature/accounts/domain). */
export const CARD_LOOKS = ["ink", "plum", "ember", "teal"] as const;
export type CardLook = (typeof CARD_LOOKS)[number];

export type CardLookArt = {
  color: string;
  /** Radial glow centre as fractions of the card box (phone `art_card_*.xml`). */
  glowX: number;
  glowY: number;
};

export const CARD_LOOK_ART: Readonly<Record<CardLook, CardLookArt>> = {
  ink: { color: "#2A62C4", glowX: 0.7, glowY: 0.28 },
  plum: { color: "#8E2C59", glowX: 0.76, glowY: 0.36 },
  ember: { color: "#B65424", glowX: 0.34, glowY: 0.26 },
  teal: { color: "#1C6A5D", glowX: 0.58, glowY: 0.2 },
};

/** Java/Kotlin `String.hashCode`, so the same account id picks the same look on both platforms. */
export function javaStringHash(text: string): number {
  let hash: number = 0;
  for (let index: number = 0; index < text.length; index++) {
    hash = (Math.imul(31, hash) + text.charCodeAt(index)) | 0;
  }
  return hash;
}

/** A stored colour wins when it matches a look; otherwise the account id picks one, stably. */
export function cardLookOf(colorHex: string | null | undefined, accountId: string): CardLook {
  const wanted: string | null = colorHex?.toLowerCase() ?? null;
  const exact: CardLook | undefined = CARD_LOOKS.find((look) => CARD_LOOK_ART[look].color.toLowerCase() === wanted);
  if (exact !== undefined) {
    return exact;
  }
  return CARD_LOOKS[Math.abs(javaStringHash(accountId) % CARD_LOOKS.length)];
}
