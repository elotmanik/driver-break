import { render, screen } from '@testing-library/react';
import App from './App';
import { FakeAuthSource, FakeProfileSource } from './test/fakes';

describe('App', () => {
  it('mounts the router and the auth provider, and sends a signed-out visitor to /sign-in', async () => {
    render(<App authSource={new FakeAuthSource(null)} profileSource={new FakeProfileSource()} />);

    expect(await screen.findByRole('heading', { level: 1, name: 'Connexion' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/sign-in');
  });
});
