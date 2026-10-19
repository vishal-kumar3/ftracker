import "../app.css";
import { mount } from "svelte";
import Gallery from "./Gallery.svelte";

const target: HTMLElement | null = document.getElementById("app");
if (target === null) {
  throw new Error("Missing #app mount point");
}

mount(Gallery, { target });
