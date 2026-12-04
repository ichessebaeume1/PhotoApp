package de.dhbw.photoalbum.ui;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.AlbumDetails;
import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoPageRequest;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.service.AlbumApplicationService;
import de.dhbw.photoalbum.application.service.PhotoApplicationService;
import de.dhbw.photoalbum.application.service.TrashApplicationService;
import de.dhbw.photoalbum.application.usecase.AddPhotoUseCase;
import de.dhbw.photoalbum.application.usecase.DeleteAlbumUseCase;
import de.dhbw.photoalbum.application.usecase.ManageAlbumsUseCase;
import de.dhbw.photoalbum.application.usecase.ManagePhotosUseCase;
import de.dhbw.photoalbum.application.usecase.ManageTrashUseCase;
import de.dhbw.photoalbum.domain.AlbumFull;
import de.dhbw.photoalbum.domain.DuplicatePhoto;
import de.dhbw.photoalbum.domain.SortOrder;
import de.dhbw.photoalbum.domain.ValidationError;
import de.dhbw.photoalbum.domain.VersionConflict;
import de.dhbw.photoalbum.infrastructure.FileAlbumRepository;
import de.dhbw.photoalbum.infrastructure.FileImageFactsInspector;
import de.dhbw.photoalbum.infrastructure.FilePhotoStorage;
import de.dhbw.photoalbum.infrastructure.FileTrashStorage;
import de.dhbw.photoalbum.infrastructure.Sha256ImageHasher;
import de.dhbw.photoalbum.infrastructure.StagingArea;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.AdjustmentEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;

public final class Main {
    private static final int INITIAL_PHOTO_PAGE_SIZE = 100;
    private static final int PHOTO_PAGE_SIZE = 50;
    private static final int PREVIEW_CACHE_SIZE = 150;

    private final ManageAlbumsUseCase albums;
    private final DeleteAlbumUseCase deletions;
    private final ManagePhotosUseCase photos;
    private final AddPhotoUseCase photoImports;
    private final ManageTrashUseCase trash;
    private final JFrame window = new JFrame("Photo Album");
    private final DefaultListModel<AlbumSummary> albumModel = new DefaultListModel<>();
    private final JList<AlbumSummary> albumList = new JList<>(albumModel);
    private final DefaultListModel<PhotoView> photoModel = new DefaultListModel<>();
    private final JList<PhotoView> photoList = new JList<>(photoModel);
    private final JLabel albumDescription = new JLabel(" ");
    private final JButton loadMoreButton = new JButton("Weitere Fotos laden");
    private final JButton createButton = new JButton("Album erstellen");
    private final JButton renameButton = new JButton("Umbenennen");
    private final JButton editDescriptionButton = new JButton("Beschreibung bearbeiten");
    private final JButton deleteAlbumButton = new JButton("Album löschen");
    private final JButton addPhotoButton = new JButton("Foto hinzufügen");
    private final JButton editPhotoButton = new JButton("Titel / Beschreibung");
    private final JButton editTagsButton = new JButton("Tags bearbeiten");
    private final JButton sharePhotoButton = new JButton("Zu Album hinzufügen");
    private final JButton trashButton = new JButton("Papierkorb");
    private final JButton filterTagButton = new JButton("Tag-Filter");
    private final JLabel matchCountLabel = new JLabel();
    private String filterTag;
    private final JButton removePhotoButton = new JButton("Foto entfernen");
    private final JButton refreshButton = new JButton("Aktualisieren");
    private final JComboBox<SortOrder> sortOrderBox = new JComboBox<>(SortOrder.values());
    private final Map<UUID, ImageIcon> previewCache =
        new LinkedHashMap<>(PREVIEW_CACHE_SIZE, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, ImageIcon> eldest) {
                return size() > PREVIEW_CACHE_SIZE;
            }
        };
    private final Set<UUID> previewsLoading = new HashSet<>();
    private JScrollPane photoScrollPane;
    private SortOrder sortOrder = SortOrder.NEWEST_FIRST;
    private int photoOffset;
    private boolean hasMorePhotos;
    private boolean busy;
    private boolean updatingAlbumSelection;

    private Main(ManageAlbumsUseCase albums, DeleteAlbumUseCase deletions,
                 ManagePhotosUseCase photos, AddPhotoUseCase photoImports, ManageTrashUseCase trash) {
        this.albums = Objects.requireNonNull(albums);
        this.deletions = Objects.requireNonNull(deletions);
        this.photos = Objects.requireNonNull(photos);
        this.photoImports = Objects.requireNonNull(photoImports);
        this.trash = Objects.requireNonNull(trash);
    }

    public static void main(String[] args) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            System.out.println("Die Benutzeroberfläche benötigt eine grafische Umgebung.");
            return;
        }

        Clock clock = Clock.systemUTC();
        Path dataDirectory = Path.of(System.getProperty("user.home"), ".photo-album")
            .toAbsolutePath().normalize();
        FileAlbumRepository albumRepository = new FileAlbumRepository(dataDirectory);
        StagingArea staging = new StagingArea(dataDirectory);
        staging.removeLeftovers();
        FileTrashStorage trash = new FileTrashStorage(
            dataDirectory, albumRepository, clock, Duration.ofDays(30)
        );
        trash.recover();
        FilePhotoStorage photoStorage = new FilePhotoStorage(
            dataDirectory, staging, albumRepository, trash, clock
        );
        AlbumApplicationService albumService =
            new AlbumApplicationService(albumRepository, photoStorage, clock);
        PhotoApplicationService photoService = new PhotoApplicationService(
            albumRepository, photoStorage,
            new FileImageFactsInspector(staging), new Sha256ImageHasher(staging)
        );
        TrashApplicationService trashService = new TrashApplicationService(albumRepository, trash, clock);
        var cleanup = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(task -> {
            Thread worker = new Thread(task, "photo-album-papierkorb");
            worker.setDaemon(true);
            return worker;
        });
        cleanup.scheduleWithFixedDelay(() -> {
            try {
                trashService.purgeExpired();
            } catch (RuntimeException error) {
                System.getLogger(Main.class.getName()).log(System.Logger.Level.WARNING,
                        "Papierkorb konnte nicht vollständig bereinigt werden.", error);
            }
        }, 0, 1, java.util.concurrent.TimeUnit.DAYS);

        SwingUtilities.invokeLater(() ->
            new Main(albumService, albumService, photoService, photoService, trashService).createWindow()
        );
    }

    private void createWindow() {
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setLayout(new BorderLayout());

        JToolBar toolbar = new JToolBar();
        toolbar.setFloatable(false);
        toolbar.add(createButton);
        toolbar.add(renameButton);
        toolbar.add(editDescriptionButton);
        toolbar.add(deleteAlbumButton);
        toolbar.addSeparator();
        toolbar.add(addPhotoButton);
        toolbar.add(editPhotoButton);
        toolbar.add(editTagsButton);
        toolbar.add(sharePhotoButton);
        toolbar.add(filterTagButton);
        toolbar.add(matchCountLabel);
        toolbar.add(trashButton);
        toolbar.add(removePhotoButton);
        toolbar.addSeparator();
        toolbar.add(new JLabel("Fotos sortieren: "));
        toolbar.add(sortOrderBox);
        toolbar.add(refreshButton);

        albumList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        albumList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                JLabel label = (JLabel) super.getListCellRendererComponent(
                    list, value, index, selected, focused
                );
                if (value instanceof AlbumSummary album) {
                    label.setText(album.name() + " (" + album.photoCount() + " Fotos)");
                }
                return label;
            }
        });

        photoList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        photoList.setFixedCellHeight(76);
        photoList.setCellRenderer(new PhotoRenderer());
        photoList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateActionState();
            }
        });

        JPanel photoPanel = new JPanel(new BorderLayout());
        albumDescription.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
        photoPanel.add(albumDescription, BorderLayout.NORTH);
        photoScrollPane = new JScrollPane(photoList);
        photoScrollPane.getVerticalScrollBar().addAdjustmentListener(this::scrollChanged);
        photoList.addMouseWheelListener(event -> SwingUtilities.invokeLater(this::loadMoreAtEnd));
        photoPanel.add(photoScrollPane, BorderLayout.CENTER);
        loadMoreButton.setVisible(false);
        photoPanel.add(loadMoreButton, BorderLayout.SOUTH);

        JSplitPane content = new JSplitPane(
            JSplitPane.HORIZONTAL_SPLIT,
            new JScrollPane(albumList),
            photoPanel
        );
        content.setDividerLocation(260);

        window.add(toolbar, BorderLayout.NORTH);
        window.add(content, BorderLayout.CENTER);
        window.setSize(1000, 650);
        window.setMinimumSize(new Dimension(760, 480));
        window.setLocationRelativeTo(null);

        createButton.addActionListener(event -> createAlbum());
        renameButton.addActionListener(event -> renameAlbum());
        editDescriptionButton.addActionListener(event -> editAlbumDescription());
        deleteAlbumButton.addActionListener(event -> deleteAlbum());
        addPhotoButton.addActionListener(event -> addPhoto());
        editPhotoButton.addActionListener(event -> editPhotoMetadata());
        editTagsButton.addActionListener(event -> editPhotoTags());
        sharePhotoButton.addActionListener(event -> sharePhoto());
        filterTagButton.addActionListener(event -> filterByTag());
        trashButton.addActionListener(event -> showTrash());
        removePhotoButton.addActionListener(event -> removePhoto());
        refreshButton.addActionListener(event -> refreshAlbums(null));
        loadMoreButton.addActionListener(event -> loadMorePhotos());
        albumList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !updatingAlbumSelection) {
                refreshSelectedAlbum();
            }
        });
        sortOrderBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                JLabel label = (JLabel) super.getListCellRendererComponent(
                    list, value, index, selected, focused
                );
                if (value == SortOrder.NEWEST_FIRST) {
                    label.setText("Neueste zuerst");
                } else if (value == SortOrder.ALPHABETICAL) {
                    label.setText("Alphabetisch");
                }
                return label;
            }
        });
        sortOrderBox.addActionListener(event -> {
            SortOrder selected = (SortOrder) sortOrderBox.getSelectedItem();
            if (selected != null && selected != sortOrder) {
                sortOrder = selected;
                refreshSelectedAlbum();
            }
        });

        refreshAlbums(null);
        updateActionState();
        window.setVisible(true);
    }

    private void refreshAlbums(UUID preferredId) {
        UUID selectedId = preferredId != null ? preferredId : selectedAlbumId();
        runAsync(albums::listAlbums, list -> {
            updatingAlbumSelection = true;
            albumModel.clear();
            list.forEach(albumModel::addElement);
            int selectedIndex = findAlbumIndex(selectedId);
            if (selectedIndex < 0 && !list.isEmpty()) {
                selectedIndex = 0;
            }
            if (selectedIndex >= 0) {
                albumList.setSelectedIndex(selectedIndex);
            } else {
                albumDescription.setText("Noch keine Alben vorhanden.");
                photoModel.clear();
                previewCache.clear();
                photoOffset = 0;
                hasMorePhotos = false;
            }
            updatingAlbumSelection = false;
            updateActionState();
            if (selectedAlbum() != null) {
                refreshSelectedAlbum();
            }
        });
    }

    private void refreshSelectedAlbum() {
        matchCountLabel.setText("");
        UUID albumId = selectedAlbumId();
        if (albumId == null) {
            albumDescription.setText(" ");
            photoModel.clear();
            updateActionState();
            return;
        }
        photoModel.clear();
        previewCache.clear();
        photoOffset = 0;
        hasMorePhotos = false;
        PhotoPageRequest request = new PhotoPageRequest(0, INITIAL_PHOTO_PAGE_SIZE, filterTag);
        runAsync(() -> new AlbumPage(
            albums.getAlbum(albumId),
            photos.listPhotos(albumId, request, sortOrder)
        ), data -> {
            if (!albumId.equals(selectedAlbumId())) {
                return;
            }
            int index = albumList.getSelectedIndex();
            if (index >= 0) {
                albumModel.setElementAt(data.details().summary(), index);
            }
            albumDescription.setText("<html><b>" + escape(data.details().summary().name()) +
                "</b><br>" + escape(descriptionOrDefault(data.details().description())) + "</html>");
            appendPhotoPage(data.page(), false);
        });
    }

    private void loadMorePhotos() {
        UUID albumId = selectedAlbumId();
        if (busy || !hasMorePhotos || albumId == null) {
            return;
        }
        int requestedOffset = photoOffset;
        int pageSize = requestedOffset == 0 ? INITIAL_PHOTO_PAGE_SIZE : PHOTO_PAGE_SIZE;
        PhotoPageRequest request = new PhotoPageRequest(requestedOffset, pageSize, filterTag);
        runAsync(() -> photos.listPhotos(albumId, request, sortOrder),
            page -> {
                if (albumId.equals(selectedAlbumId())) {
                    appendPhotoPage(page, true);
                }
            });
    }

    private void appendPhotoPage(PhotoPage page, boolean append) {
        matchCountLabel.setText(filterTag == null ? "" : filterTag + " · " + page.totalMatches() + " Treffer");
        if (!append) {
            photoModel.clear();
        }
        for (PhotoView photo : page.previews()) {
            photoModel.addElement(photo);
        }
        photoOffset = page.offset() + page.previews().size();
        hasMorePhotos = page.hasMore();
        loadMoreButton.setVisible(hasMorePhotos);
        loadMoreButton.setText("Weitere 50 Fotos laden");
        updateActionState();
    }

    private void scrollChanged(AdjustmentEvent event) {
        if (event.getValueIsAdjusting()) {
            loadMoreAtEnd();
        }
    }

    private void loadMoreAtEnd() {
        if (photoScrollPane == null || busy || !hasMorePhotos) {
            return;
        }
        var scrollbar = photoScrollPane.getVerticalScrollBar();
        if (scrollbar.getValue() + scrollbar.getVisibleAmount() >= scrollbar.getMaximum() - 12) {
            loadMorePhotos();
        }
    }

    private void createAlbum() {
        JTextArea name = textArea("");
        JTextArea description = textArea("");
        Object[] fields = {new JLabel("Name:"), name, new JLabel("Beschreibung:"), description};
        if (JOptionPane.showConfirmDialog(window, fields, "Album erstellen",
            JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            runAsync(() -> albums.createAlbum(name.getText(), description.getText()),
                created -> refreshAlbums(created.summary().id()));
        }
    }

    private void renameAlbum() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        String name = JOptionPane.showInputDialog(window, "Neuer Name:", selected.name());
        if (name != null) {
            runAsync(() -> {
                AlbumDetails latest = albums.getAlbum(selected.id());
                return albums.renameAlbum(selected.id(), name, latest.summary().version());
            }, renamed -> refreshAlbums(selected.id()));
        }
    }

    private void editAlbumDescription() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        runAsync(() -> albums.getAlbum(selected.id()), details -> {
            JTextArea description = textArea(details.description() == null ? "" : details.description());
            if (JOptionPane.showConfirmDialog(window, description, "Albumbeschreibung",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                runAsync(() -> albums.editAlbumDescription(selected.id(), description.getText(),
                    details.summary().version()), ignored -> refreshSelectedAlbum());
            }
        });
    }

    private void deleteAlbum() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        runAsync(() -> deletions.requestDeletion(selected.id()), preview -> {
            int result = JOptionPane.showConfirmDialog(window,
                "Soll das Album \"" + preview.name() + "\" mit " + preview.photoCount()
                    + " Fotos gelöscht werden? Die Zuordnungen dieses Albums werden in den Papierkorb verschoben.",
                "Album löschen", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (result == JOptionPane.OK_OPTION) {
                runAsync(() -> {
                    deletions.confirmDeletion(preview.id(), preview.version());
                    return null;
                }, ignored -> refreshAlbums(null));
            }
        });
    }

    private void addPhoto() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileFilter(new FileNameExtensionFilter(
            "Foto (JPG, JPEG, PNG, SVG)", "jpg", "jpeg", "png", "svg"
        ));
        if (chooser.showOpenDialog(window) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File[] selectedFiles = chooser.getSelectedFiles();
        JTextArea title = textArea("");
        JTextArea description = textArea("");
        Object[] fields = {new JLabel("Fototitel (bei Mehrfachauswahl für alle Fotos):"), title,
            new JLabel("Fotobeschreibung:"), description};
        if (JOptionPane.showConfirmDialog(window, fields, "Fotodetails",
            JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        String enteredTitle = title.getText();
        String enteredDescription = description.getText();
        runAsync(() -> {
            int imported = 0;
            List<String> rejected = new ArrayList<>();
            for (File file : selectedFiles) {
                try {
                    photoImports.addPhoto(new AddPhotoCommand(
                        selected.id(), new SourceRef(file.toURI()), enteredTitle, enteredDescription
                    ));
                    imported++;
                } catch (RuntimeException error) {
                    rejected.add(file.getName() + ": " + message(error));
                }
            }
            return new ImportResult(imported, rejected);
        }, result -> {
            if (!result.rejected().isEmpty()) {
                JOptionPane.showMessageDialog(window,
                    "Importiert: " + result.imported() + "\nAbgelehnt:\n"
                        + String.join("\n", result.rejected()),
                    "Import abgeschlossen", JOptionPane.WARNING_MESSAGE);
            }
            refreshSelectedAlbum();
        });
    }

    private void editPhotoMetadata() {
        AlbumSummary album = requireSelectedAlbum();
        PhotoView photo = photoList.getSelectedValue();
        if (album == null || photo == null) {
            showSelectionMessage();
            return;
        }
        runAsync(() -> albums.getAlbum(album.id()), details -> {
            JTextArea title = textArea(photo.title());
            JTextArea description = textArea(photo.description() == null ? "" : photo.description());
            Object[] fields = {new JLabel("Titel:"), title, new JLabel("Beschreibung:"), description};
            if (JOptionPane.showConfirmDialog(window, fields, "Foto bearbeiten",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                runAsync(() -> photos.editPhotoMetadata(album.id(), photo.id(), title.getText(),
                    description.getText(), details.summary().version()),
                    ignored -> refreshSelectedAlbum());
            }
        });
    }

    private void filterByTag() {
        String entered = JOptionPane.showInputDialog(window, "Tag eingeben. Leer lassen, um alle Fotos anzuzeigen.",
                filterTag == null ? "" : filterTag);
        if (entered != null) {
            try {
                filterTag = new PhotoPageRequest(0, 0, entered).tag();
                refreshSelectedAlbum();
            } catch (ValidationError error) {
                JOptionPane.showMessageDialog(window, error.getMessage(), "Ungültiger Tag", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void editPhotoTags() {
        AlbumSummary album = selectedAlbum();
        PhotoView photo = photoList.getSelectedValue();
        if (album == null || photo == null) {
            return;
        }
        JTextField[] fields = new JTextField[5];
        Object[] inputs = new Object[fields.length + 1];
        inputs[0] = new JLabel("Bis zu fünf Tags. Leere Felder werden übersprungen.");
        for (int index = 0; index < fields.length; index++) {
            fields[index] = new JTextField(index < photo.tags().size() ? photo.tags().get(index) : "", 20);
            inputs[index + 1] = fields[index];
        }
        if (JOptionPane.showConfirmDialog(window, inputs, "Tags bearbeiten",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            List<String> tags = java.util.Arrays.stream(fields).map(JTextField::getText)
                    .filter(tag -> !tag.isBlank()).toList();
            runAsync(() -> photos.editPhotoTags(album.id(), photo.id(), tags, album.version()),
                    ignored -> refreshSelectedAlbum());
        }
    }

    private void sharePhoto() {
        UUID sourceId = selectedAlbumId();
        PhotoView photo = photoList.getSelectedValue();
        if (sourceId == null || photo == null) {
            return;
        }
        runAsync(albums::listAlbums, activeAlbums -> {
            List<AlbumSummary> targets = activeAlbums.stream()
                    .filter(album -> !album.id().equals(sourceId)).toList();
            if (targets.isEmpty()) {
                JOptionPane.showMessageDialog(window, "Es gibt kein weiteres Album.");
                return;
            }
            JComboBox<String> choices = new JComboBox<>(targets.stream().map(AlbumSummary::name).toArray(String[]::new));
            if (JOptionPane.showConfirmDialog(window, choices, "Zu Album hinzufügen",
                    JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                UUID targetId = targets.get(choices.getSelectedIndex()).id();
                runAsync(() -> photos.addExistingPhoto(sourceId, photo.id(), targetId),
                        ignored -> refreshAlbums(targetId));
            }
        });
    }

    private void showTrash() {
        runAsync(trash::listTrash, entries -> {
            if (entries.isEmpty()) {
                JOptionPane.showMessageDialog(window, "Der Papierkorb ist leer.");
                return;
            }
            JComboBox<String> choices = new JComboBox<>(entries.stream().map(entry ->
                    (entry.isAlbum() ? "Album: " : "Foto: ") + entry.title() + " · " + entry.deletedAt()
            ).toArray(String[]::new));
            int action = JOptionPane.showOptionDialog(window, choices, "Papierkorb",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
                    new String[]{"Wiederherstellen", "Endgültig löschen", "Schließen"}, null);
            UUID entryId = entries.get(choices.getSelectedIndex()).id();
            if (action == 0) {
                runAsync(() -> {
                    trash.restore(entryId);
                    return null;
                }, ignored -> refreshAlbums(selectedAlbumId()));
            } else if (action == 1) {
                runAsync(() -> trash.requestPermanentDeletion(entryId), entry -> {
                    if (JOptionPane.showConfirmDialog(window, "Papierkorbeintrag „" + entry.title()
                            + "“ endgültig löschen?", "Löschung bestätigen", JOptionPane.OK_CANCEL_OPTION)
                            == JOptionPane.OK_OPTION) {
                        runAsync(() -> {
                            trash.confirmPermanentDeletion(entryId);
                            return null;
                        }, ignored -> refreshAlbums(selectedAlbumId()));
                    }
                });
            }
        });
    }

    private void removePhoto() {
        AlbumSummary album = requireSelectedAlbum();
        PhotoView photo = photoList.getSelectedValue();
        if (album == null || photo == null) {
            showSelectionMessage();
            return;
        }
        int result = JOptionPane.showConfirmDialog(window,
            "Soll das Foto \"" + photo.title() + "\" entfernt werden?",
            "Foto entfernen", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (result == JOptionPane.OK_OPTION) {
            runAsync(() -> {
                AlbumDetails details = albums.getAlbum(album.id());
                photos.removePhoto(album.id(), photo.id(), details.summary().version());
                return null;
            }, ignored -> refreshSelectedAlbum());
        }
    }

    private <T> void runAsync(Supplier<T> operation, Consumer<T> onSuccess) {
        if (busy) {
            return;
        }
        setBusy(true);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return operation.get();
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    showError("Aktion unterbrochen", "Die Aktion wurde unterbrochen.");
                } catch (ExecutionException error) {
                    showError("Aktion fehlgeschlagen", message(error.getCause()));
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        window.setCursor(Cursor.getPredefinedCursor(
            busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR
        ));
        updateActionState();
        albumList.setEnabled(!busy);
        photoList.setEnabled(!busy);
        sortOrderBox.setEnabled(!busy && selectedAlbum() != null);
    }

    private void updateActionState() {
        boolean albumSelected = selectedAlbum() != null;
        boolean photoSelected = photoList.getSelectedValue() != null;
        createButton.setEnabled(!busy);
        renameButton.setEnabled(!busy && albumSelected);
        editDescriptionButton.setEnabled(!busy && albumSelected);
        deleteAlbumButton.setEnabled(!busy && albumSelected);
        addPhotoButton.setEnabled(!busy && albumSelected);
        editPhotoButton.setEnabled(!busy && albumSelected && photoSelected);
        editTagsButton.setEnabled(!busy && albumSelected && photoSelected);
        sharePhotoButton.setEnabled(!busy && albumSelected && photoSelected);
        filterTagButton.setEnabled(!busy && albumSelected);
        trashButton.setEnabled(!busy);
        removePhotoButton.setEnabled(!busy && albumSelected && photoSelected);
        refreshButton.setEnabled(!busy);
        loadMoreButton.setEnabled(!busy && hasMorePhotos);
        sortOrderBox.setEnabled(!busy && albumSelected);
    }

    private void showError(String title, String detail) {
        JOptionPane.showMessageDialog(window, detail, title, JOptionPane.ERROR_MESSAGE);
    }

    private void showSelectionMessage() {
        JOptionPane.showMessageDialog(window,
            "Bitte wählen Sie zuerst ein Album und gegebenenfalls ein Foto aus.",
            "Keine Auswahl", JOptionPane.INFORMATION_MESSAGE);
    }

    private AlbumSummary requireSelectedAlbum() {
        AlbumSummary selected = selectedAlbum();
        if (selected == null) {
            showSelectionMessage();
        }
        return selected;
    }

    private AlbumSummary selectedAlbum() {
        return albumList.getSelectedValue();
    }

    private UUID selectedAlbumId() {
        AlbumSummary selected = selectedAlbum();
        return selected == null ? null : selected.id();
    }

    private int findAlbumIndex(UUID id) {
        if (id == null) {
            return -1;
        }
        for (int index = 0; index < albumModel.size(); index++) {
            if (albumModel.get(index).id().equals(id)) {
                return index;
            }
        }
        return -1;
    }

    private JTextArea textArea(String value) {
        JTextArea area = new JTextArea(value);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setColumns(30);
        area.setRows(3);
        return area;
    }

    private ImageIcon previewIcon(PhotoView photo) {
        ImageIcon icon = previewCache.get(photo.id());
        if (icon != null) {
            return icon;
        }
        if (photo.previewRef() == null) {
            return placeholderIcon("Foto");
        }
        UUID albumId = selectedAlbumId();
        if (albumId != null && previewsLoading.add(photo.id())) {
            new SwingWorker<ImageIcon, Void>() {
                @Override
                protected ImageIcon doInBackground() {
                    try {
                        byte[] bytes = photos.readPreview(albumId, photo.previewRef());
                        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                        if (image == null) {
                            throw new StorageError("Die Foto-Vorschau ist kein lesbares Bild.");
                        }
                        BufferedImage scaled = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
                        Graphics2D graphics = scaled.createGraphics();
                        try {
                            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                                RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                            graphics.drawImage(image, 0, 0, 64, 64, null);
                        } finally {
                            graphics.dispose();
                        }
                        return new ImageIcon(scaled);
                    } catch (IOException error) {
                        throw new StorageError("Die Foto-Vorschau konnte nicht gelesen werden.", error);
                    }
                }

                @Override
                protected void done() {
                    previewsLoading.remove(photo.id());
                    try {
                        previewCache.put(photo.id(), get());
                        photoList.repaint();
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                        showError("Vorschau unterbrochen", "Die Foto-Vorschau konnte nicht geladen werden.");
                    } catch (ExecutionException error) {
                        showError("Vorschau fehlgeschlagen", message(error.getCause()));
                    }
                }
            }.execute();
        }
        return placeholderIcon("Lädt …");
    }

    private ImageIcon placeholderIcon(String text) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(220, 220, 220));
            graphics.fillRect(0, 0, 64, 64);
            graphics.setColor(Color.DARK_GRAY);
            graphics.drawString(text, 8, 36);
        } finally {
            graphics.dispose();
        }
        return new ImageIcon(image);
    }

    private static String descriptionOrDefault(String value) {
        return value == null || value.isBlank() ? "Keine Beschreibung" : value;
    }

    private static String message(Throwable error) {
        if (error == null || error.getMessage() == null || error.getMessage().isBlank()) {
            return "Bitte Eingaben prüfen und erneut versuchen.";
        }
        if (error instanceof ValidationError || error instanceof DuplicatePhoto
            || error instanceof AlbumFull || error instanceof VersionConflict
            || error instanceof AlbumNotFound || error instanceof PhotoNotFound
            || error instanceof PersistenceError || error instanceof StorageError) {
            return error.getMessage();
        }
        return "Unerwarteter Fehler: " + error.getMessage();
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private record AlbumPage(AlbumDetails details, PhotoPage page) {}

    private record ImportResult(int imported, List<String> rejected) {
        private ImportResult {
            rejected = List.copyOf(rejected);
        }
    }

    private final class PhotoRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(
                list, value, index, selected, focused
            );
            if (!(value instanceof PhotoView photo)) {
                return label;
            }
            label.setText("<html><b>" + escape(photo.title()) + "</b><br>"
                + escape(descriptionOrDefault(photo.description())) + "</html>");
            label.setIconTextGap(12);
            label.setIcon(previewIcon(photo));
            label.setBackground(selected ? list.getSelectionBackground() : Color.WHITE);
            return label;
        }
    }
}
