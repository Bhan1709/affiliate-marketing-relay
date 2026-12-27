import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { catalogApi } from '../api/catalog';
import { errorMessage } from '../api/http';
import type { Program } from '../api/types';

export const PROGRAM_STORAGE_KEY = 'relay_console_program';

function readSavedSlug(): string | null {
  try {
    return localStorage.getItem(PROGRAM_STORAGE_KEY);
  } catch {
    return null;
  }
}

function saveSlug(slug: string | null): void {
  try {
    if (slug) localStorage.setItem(PROGRAM_STORAGE_KEY, slug);
    else localStorage.removeItem(PROGRAM_STORAGE_KEY);
  } catch {
    // Storage can be blocked; switching programs still works for this tab.
  }
}

export const useProgramStore = defineStore('program', () => {
  const programs = ref<Program[]>([]);
  const currentSlug = ref<string | null>(readSavedSlug());
  const loading = ref(false);
  const loaded = ref(false);
  const error = ref('');

  const currentProgram = computed<Program | null>(
    () => programs.value.find((program) => program.slug === currentSlug.value) ?? null
  );

  function ensureValidSelection(): void {
    if (programs.value.length === 0) {
      currentSlug.value = null;
      saveSlug(null);
      return;
    }
    if (!programs.value.some((program) => program.slug === currentSlug.value)) {
      currentSlug.value = programs.value[0].slug;
      saveSlug(currentSlug.value);
    }
  }

  async function load(token: string, force = false): Promise<void> {
    if (loaded.value && !force) {
      ensureValidSelection();
      return;
    }
    loading.value = true;
    error.value = '';
    try {
      programs.value = await catalogApi.programs(token);
      loaded.value = true;
      ensureValidSelection();
    } catch (failure) {
      error.value = errorMessage(failure, 'Could not load programs.');
    } finally {
      loading.value = false;
    }
  }

  function select(slug: string): void {
    if (!programs.value.some((program) => program.slug === slug)) return;
    currentSlug.value = slug;
    saveSlug(slug);
  }

  function replace(program: Program): void {
    const index = programs.value.findIndex((entry) => entry.id === program.id);
    if (index >= 0) programs.value.splice(index, 1, program);
    else programs.value.push(program);
  }

  /** Forgets everything on sign-out so the next operator starts clean. */
  function reset(): void {
    programs.value = [];
    currentSlug.value = null;
    loaded.value = false;
    loading.value = false;
    error.value = '';
    saveSlug(null);
  }

  return {
    programs,
    currentSlug,
    currentProgram,
    loading,
    loaded,
    error,
    load,
    select,
    replace,
    reset
  };
});
