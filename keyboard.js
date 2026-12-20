function mountKeyboard(element, textarea) {
  const icons = {
    Shift: 'M3 12 12 3l9 9h-5v9H8v-9Z',
    Backspace: 'M9 5h13v14H9l-7-7Z M12 9l6 6m0-6-6 6',
    Enter: 'M20 5v10H4m6-6-6 6 6 6'
  };
  const graphemes = new Intl.Segmenter();
  let shift = false;
  let symbols = false;
  element.classList.add('android-keys');

  function render() {
    const rows = [
      [...'1234567890'],
      [...(symbols ? '!@#$%^&*()' : 'qwertyuiop')],
      [...(symbols ? '-+=_/:;\'"?' : 'asdfghjkl')],
      [...(symbols ? '[]{}<>\\|~' : ['Shift', ...'zxcvbnm']), 'Backspace'],
      [symbols ? 'ABC' : '?123', ',', 'Space', '.', 'Enter']
    ];
    element.replaceChildren();
    for (const keys of rows) {
      const row = document.createElement('div');
      for (let key of keys) {
        if (shift && key.length === 1) key = key.toUpperCase();
        const button = document.createElement('button');
        button.type = 'button';
        button.dataset.key = key;
        if (icons[key]) {
          button.setAttribute('aria-label', key);
          button.innerHTML = `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round" aria-hidden="true"><path d="${icons[key]}"/></svg>`;
        } else {
          button.textContent = key === 'Space' ? 'English' : key;
        }
        if (key === 'Space') button.setAttribute('aria-label', 'Space');
        if (key === 'Shift') button.setAttribute('aria-pressed', shift);
        row.append(button);
      }
      element.append(row);
    }
  }

  element.onpointerdown = event => event.preventDefault();
  element.onclick = event => {
    const key = event.target.closest('button')?.dataset.key;
    if (!key || textarea.disabled || textarea.readOnly) return;
    textarea.focus({ preventScroll: true });
    if (key === 'Shift' || key === '?123' || key === 'ABC') {
      shift = key === 'Shift' && !shift;
      if (key !== 'Shift') symbols = !symbols;
      return render();
    }

    let start = textarea.selectionStart;
    const end = textarea.selectionEnd;
    const text = { Space: ' ', Enter: '\n', Backspace: '' }[key] ?? key;
    if (key === 'Backspace' && start === end) {
      if (!start) return;
      start = graphemes.segment(textarea.value).containing(start - 1).index;
    }
    if (textarea.maxLength >= 0 && textarea.value.length - (end - start) + text.length > textarea.maxLength) return;
    textarea.setRangeText(text, start, end, 'end');
    if (shift && /^[A-Z]$/.test(key)) {
      shift = false;
      render();
    }
    const inputType = { Backspace: 'deleteContentBackward', Enter: 'insertLineBreak' }[key] || 'insertText';
    textarea.dispatchEvent(new InputEvent('input', {
      bubbles: true, composed: true, inputType, data: inputType === 'insertText' ? text : null
    }));
  };
  render();
}
