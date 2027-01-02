import { setupWorker } from 'msw/browser';
import { createHandlers } from './handlers';

export const worker = setupWorker(...createHandlers({ demo: localStorage.getItem('mock-demo') !== null }));
