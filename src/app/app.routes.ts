import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    title: 'Paylife Tests',
    loadComponent: () =>
      import('./components/bawag/paylife-tests/paylife-tests.component').then(
        (c) => c.PaylifeTestsComponent
      ),
  },
  { path: '**', redirectTo: '' },
];
