import Dashboard from './Dashboard.jsx'
import AuthPages from './components/AuthPages.jsx'
import { useAuth } from './useAuth.js'

/** Shows the live dashboard to a logged-in person, and the login pages to everyone else. */
export default function App() {
    const { user, setUser, login, register, logout } = useAuth()

    if (user === undefined) {
        return <main />
    }

    if (user === null) {
        return <AuthPages login={login} register={register} />
    }

    return (
        <Dashboard
            user={user}
            onLogout={logout}
            onUserChange={setUser}
        />
    )
}