<script lang="ts">
  import { CATEGORIES, labelCategory } from "../categories";

  type Props = {
    value: string | null;
    disabled?: boolean;
    onChange: (categoryId: string | null) => void;
  };

  let { value, disabled = false, onChange }: Props = $props();
</script>

<select
  class="control control-compact picker"
  {disabled}
  value={value ?? ""}
  aria-label="Category"
  onchange={(event) => {
    const next = (event.currentTarget as HTMLSelectElement).value;
    onChange(next === "" ? null : next);
  }}
>
  <option value="">Uncategorized</option>
  {#each CATEGORIES as category}
    <option value={category}>{labelCategory(category)}</option>
  {/each}
</select>

<style>
  .picker {
    min-width: 8.5rem;
    max-width: 12rem;
  }

  .picker:disabled {
    opacity: 0.6;
  }

  @media (max-width: 720px) {
    .picker {
      min-width: 7.5rem;
      max-width: none;
      width: 100%;
    }
  }
</style>
