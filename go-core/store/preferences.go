package store

type Preferences struct {
	store *Store
}

func (s *Store) Preferences() *Preferences {
	return &Preferences{store: s}
}

func (p *Preferences) Get(key string) (string, bool, error) {
	return p.store.GetPreference(key)
}

func (p *Preferences) Put(key, value string) error {
	return p.store.PutPreference(key, value)
}

func (p *Preferences) Delete(key string) error {
	return p.store.DeletePreference(key)
}
