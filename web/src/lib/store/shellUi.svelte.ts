class ShellUi {
  addSpendOpen = $state<boolean>(false);

  openAddSpend(): void {
    this.addSpendOpen = true;
  }

  closeAddSpend(): void {
    this.addSpendOpen = false;
  }
}

/** App-wide UI state that any screen may open (Add a spend from the rail, Home, or a future N shortcut). */
export const shellUi: ShellUi = new ShellUi();
