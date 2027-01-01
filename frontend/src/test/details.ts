import { screen } from '@testing-library/react';

export function shownDetails() {
  const labels = screen.getAllByRole('term').map((term) => term.textContent);
  const values = screen.getAllByRole('definition').map((definition) => definition.textContent);
  return Object.fromEntries(labels.map((label, index) => [label, values[index]]));
}
