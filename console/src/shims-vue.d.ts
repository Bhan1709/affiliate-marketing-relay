/**
 * Lets plain TypeScript (VS Code's built-in language server, `tsc`) understand
 * imports that end in .vue. The real SFC types come from `vue-tsc` during the build.
 */
declare module '*.vue' {
  import type { Component } from 'vue';
  const component: Component;
  export default component;
}
