// Routes lazy-loadées de l'application.
import { Routes } from '@angular/router';
import { authGuard } from './core/auth.guard';
import { adminGuard } from './core/admin.guard';
import { calendarGuard } from './core/calendar.guard';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./features/home/home.component').then(m => m.HomeComponent),
  },
  {
    path: 'login',
    loadComponent: () =>
      import('./features/auth/login/login.component').then(m => m.LoginComponent),
  },
  {
    path: 'register',
    loadComponent: () =>
      import('./features/auth/register/register.component').then(m => m.RegisterComponent),
  },
  {
    path: 'auth/verify',
    loadComponent: () =>
      import('./features/auth/verify-email/verify-email.component').then(m => m.VerifyEmailComponent),
  },
  {
    path: 'auth/forgot-password',
    loadComponent: () =>
      import('./features/auth/forgot-password/forgot-password.component').then(m => m.ForgotPasswordComponent),
  },
  {
    path: 'auth/reset',
    loadComponent: () =>
      import('./features/auth/reset-password/reset-password.component').then(m => m.ResetPasswordComponent),
  },
  {
    path: 'auth/magic',
    loadComponent: () =>
      import('./features/auth/magic-login/magic-login.component').then(m => m.MagicLoginComponent),
  },
  {
    path: 'auth/invite',
    loadComponent: () =>
      import('./features/auth/invite/invite.component').then(m => m.InviteComponent),
  },
  {
    path: 'legal/confidentialite',
    loadComponent: () =>
      import('./features/legal/confidentialite.component').then(m => m.ConfidentialiteComponent),
  },
  {
    path: 'legal/mentions-legales',
    loadComponent: () =>
      import('./features/legal/mentions-legales.component').then(m => m.MentionsLegalesComponent),
  },
  {
    path: 'legal/cgu',
    loadComponent: () => import('./features/legal/cgu.component').then(m => m.CguComponent),
  },
  {
    path: 'catalog',
    loadComponent: () =>
      import('./features/catalog/catalog.component').then(m => m.CatalogComponent),
  },
  {
    path: 'dogs',
    loadComponent: () => import('./features/dogs/dogs.component').then(m => m.DogsComponent),
    canActivate: [authGuard],
  },
  {
    path: 'profile',
    loadComponent: () =>
      import('./features/profile/profile.component').then(m => m.ProfileComponent),
    canActivate: [authGuard],
  },
  {
    path: 'walks/:id/live',
    loadComponent: () =>
      import('./features/walk-live/walk-live.component').then(m => m.WalkLiveComponent),
    canActivate: [authGuard],
  },
  {
    path: 'calendar',
    loadComponent: () =>
      import('./features/calendar/calendar.component').then(m => m.CalendarComponent),
    canActivate: [authGuard, calendarGuard],
  },
  {
    path: 'admin',
    loadComponent: () => import('./features/admin/admin.component').then(m => m.AdminComponent),
    canActivate: [authGuard, adminGuard],
  },
  {
    path: 'admin/settings',
    loadComponent: () =>
      import('./features/admin/admin-settings.component').then(m => m.AdminSettingsComponent),
    canActivate: [authGuard, adminGuard],
  },
  {
    path: 'walker/today',
    loadComponent: () =>
      import('./features/walker/walker-today.component').then(m => m.WalkerTodayComponent),
    canActivate: [authGuard],
  },
  {
    path: 'booking',
    loadComponent: () =>
      import('./features/booking/booking.component').then(m => m.BookingComponent),
    canActivate: [authGuard],
  },
  {
    path: 'paiement/succes',
    loadComponent: () =>
      import('./features/payment/payment-success.component').then(m => m.PaymentSuccessComponent),
    canActivate: [authGuard],
  },
  {
    path: 'paiement/annule',
    loadComponent: () =>
      import('./features/payment/payment-cancel.component').then(m => m.PaymentCancelComponent),
    canActivate: [authGuard],
  },
  {
    path: 'messaging',
    loadComponent: () =>
      import('./features/messaging/messaging.component').then(m => m.MessagingComponent),
    canActivate: [authGuard],
  },
  {
    path: '**',
    redirectTo: '',
  },
];
