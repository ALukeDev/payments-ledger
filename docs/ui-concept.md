# UI Concept: The Hoard

**Status:** idea, not started. The ledger basics come first.

The account page shows the balance as a pile of treasure in 3D. "Hoard" describes the concept and is not the product name.

## The pile

- The pile grows with the balance. £5 is a couple of coins. Larger balances add heaps, then treasure chests, rubies and other items.
- Coins can be gold, silver or copper.
- The pile is an illusion, not a count. A stack of coins is one object, with a few loose coins around it.
- The exact balance is always shown as text.

## Transfers

- Sending money makes coins fly off the pile. Receiving money drops coins in.
- A pending payment could sit in a sealed chest until it is confirmed.

## Building it

- React and TypeScript, with Three.js for the 3D scene.
- The front end is developed alongside the backend against mock endpoints, so neither waits for the other.
- Both sides work from one agreed API description, so the mocks match the real service.
- A simple view without 3D is available for accessibility and slower devices.

## Later

- Product analytics, to see which features people use. Needs consent where the law requires it, and never includes balances or payment details.

## Open questions

1. What is the product called?
2. Which balances trigger each new kind of treasure?
3. What do gold, silver and copper coins stand for, if anything?
